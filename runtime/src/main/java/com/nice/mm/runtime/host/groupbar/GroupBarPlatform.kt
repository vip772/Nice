package com.nice.mm.runtime.host.groupbar

import android.view.View
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.MonetPalette.Role
import com.nice.mm.runtime.host.monet.MonetUiTheme
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.lifecycle.BudgetCache
import java.lang.reflect.Field
import java.lang.reflect.Method

internal object GroupBarReflection {
    fun findMethodRecursive(type: Class<*>, name: String, vararg args: Class<*>): Method? =
        runCatching {
            HostReflection.findMethod(type, name, *args)
        }
        .getOrNull()

    fun findFieldRecursive(type: Class<*>, name: String): Field? = runCatching {
        HostReflection.findField(type, name)
    }
        .getOrNull()
}

/** A distinct surface owner protects the bar from other features' native background traversal. */
object GroupBarSurface {
    interface Root

    @JvmStatic
    fun contains(view: View): Boolean {
        var current: View? = view
        while (current != null) {
            if (current is Root) return true
            current = current.parent as? View
        }
        return false
    }
}

/** Same Material3 palette as NiceTheme, resolved without an app/Compose dependency. */
internal object GroupBarPalette {
    private fun dark(view: View) = view.resources.configuration.uiMode and 0x30 == 0x20

    private fun system(view: View, name: String, fallback: Int): Int {
        if (android.os.Build.VERSION.SDK_INT < 31) return fallback
        val id = view.resources.getIdentifier(name, "color", "android")
        return if (id == 0) fallback else view.context.getColor(id)
    }

    fun primary(view: View, alpha: Int): Int {
        val fallback = system(
            view,
            if (dark(view)) "system_accent1_200" else "system_accent1_600",
            if (dark(view)) 0xffffb866.toInt() else 0xff8b5000.toInt(),
        )
        return label(view, Role.PRIMARY, fallback, alpha)
    }

    fun onSurface(view: View, alpha: Int): Int {
        val fallback = system(
            view,
            if (dark(view)) "system_neutral1_100" else "system_neutral1_900",
            if (dark(view)) 0xffe6e1e5.toInt() else 0xff1c1b1f.toInt(),
        )
        return label(view, Role.ON_SURFACE, fallback, alpha)
    }

    private fun label(view: View, role: Role, fallback: Int, alpha: Int): Int {
        val colors = MonetUiTheme.current(view.context) ?: return fallback
        if (alpha != 255) return fallback
        val originalSurface = originalSurface(view)
        return MonetUiTheme.readable(
            colors.color(role, fallback), fallback, colors.color(Role.SURFACE, originalSurface), originalSurface,
        )
    }

    private fun originalSurface(view: View): Int = system(
        view,
        if (dark(view)) "system_neutral1_900" else "system_neutral1_10",
        if (dark(view)) 0xff1c1b1f.toInt() else 0xfffffbfe.toInt(),
    )

    fun surface(view: View, alpha: Int): Int {
        val original = (originalSurface(view) and 0x00ffffff) or (alpha shl 24)
        // The bar's backdrop is unknown when it exposes the native rows or an immersive image.
        return if (alpha == 255) MonetUiTheme.color(view.context, Role.SURFACE, original) else original
    }
}

internal class GroupBarSqlCache(feature: FeatureContext) {
    private data class Key(val filter: GroupBarFilter, val sql: String)

    private val cache: BudgetCache<Key, String> = feature.cache()
    private val order = LinkedHashMap<Key, Unit>(64, .75f, true)
    private var generation = 0L

    fun rewrite(filter: GroupBarFilter, sql: String): String {
        val key = Key(filter, sql)
        val ticket =
            synchronized(this) {
                cache.get(key)?.let {
                    order[key] = Unit
                    return it
                }
                generation
            }
        // SQL tokenization stays outside the shared cache lock; switching tabs never waits for it.
        val rewritten =
            GroupBarSql.rewrite(sql, filter.predicate(), filter.explicitOfficialPredicate())
        val bytes = (sql.length.toLong() + rewritten.length) * 2 + 128
        synchronized(this) {
            if (ticket != generation || bytes > 512 * 1024 || cache.get(key) != null)
                return rewritten
            while (order.size >= 64) {
                val oldest = order.keys.first()
                order.remove(oldest)
                cache.remove(oldest)
            }
            try {
                cache.put(key, rewritten, bytes)
                order[key] = Unit
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                // Cache pressure must never disable the scoped filter for this native query.
            }
        }
        return rewritten
    }

    @Synchronized
    fun clear() {
        generation++
        order.clear()
        cache.removeIf { _, _ -> true }
    }
}

internal object GroupBarLog {
    fun e(@Suppress("UNUSED_PARAMETER") stage: String, failure: Throwable) =
        GroupBarServices.current()?.feature?.report(failure) ?: Unit
}
