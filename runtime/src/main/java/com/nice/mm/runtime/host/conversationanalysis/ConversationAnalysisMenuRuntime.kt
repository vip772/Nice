package com.nice.mm.runtime.host.conversationanalysis

import android.app.Activity
import android.app.Application
import android.content.ContextWrapper
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.view.ContextMenu
import android.view.Menu
import android.view.MenuItem
import android.view.View
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostReflection
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap

internal class ConversationAnalysisMenuRuntime(
    private val feature: FeatureContext,
    private val application: Application,
    private val host: AnalysisHostApi,
) : AutoCloseable {
    private data class Binding(val talker: String, val activity: WeakReference<Activity>)

    private val live = java.util.concurrent.atomic.AtomicBoolean(true)
    private val byItem = Collections.synchronizedMap(WeakHashMap<MenuItem, Binding>())
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val clickId = 0x4843414f

    fun install() {
        val loader = application.classLoader
        val createOwner = Class.forName("com.tencent.mm.ui.chatting.viewitems.o0", false, loader)
        val clickOwner = Class.forName("com.tencent.mm.ui.chatting.viewitems.r0", false, loader)
        val create =
            createOwner
                .getDeclaredMethod(
                    "a",
                    Class.forName("kj5.i4", false, loader),
                    View::class.java,
                    ContextMenu.ContextMenuInfo::class.java,
                )
                .apply { isAccessible = true }
        val click =
            clickOwner
                .getDeclaredMethod(
                    "onMMMenuItemSelected",
                    MenuItem::class.java,
                    Int::class.javaPrimitiveType!!,
                )
                .apply { isAccessible = true }
        check(
            create.returnType == Void.TYPE &&
                click.returnType == Void.TYPE &&
                !Modifier.isStatic(create.modifiers) &&
                !Modifier.isStatic(click.modifiers)
        )
        feature.modify(create) { call ->
            val result = call.proceed()
            if (live.get() && feature.isActive && ConversationAnalysisRuntimeConfig.enabled())
                addMenu(call.argument(0), call.argument(1) as? View)
            result
        }
        feature.modify(click) { call ->
            val item = call.argument(0) as? MenuItem
            if (live.get() && feature.isActive && item?.itemId == clickId) {
                clickItem(call.argument(0) as MenuItem)
                null
            } else call.proceed()
        }
    }

    private fun addMenu(menu: Any?, row: View?) {
        clear()
        if (menu == null || row == null || !feature.isActive) return
        val native = resolveNative(row.tag) ?: return
        val talker = readString(native, "getTalker", "field_talker", "talker")
        if (!(talker.endsWith("@chatroom") || talker.endsWith("@im.chatroom"))) return
        val activity = findActivity(row.context) ?: return
        val group = groupId(menu)
        val item = addMenuItem(menu, group) ?: return
        byItem[item] = Binding(talker, WeakReference(activity))
    }

    private fun clickItem(item: MenuItem) {
        val binding = byItem.remove(item) ?: return
        clear()
        val activity =
            binding.activity.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return
        main.post {
            if (
                !live.get() ||
                    !feature.isActive ||
                    !ConversationAnalysisRuntimeConfig.enabled() ||
                    activity.isFinishing ||
                    activity.isDestroyed
            )
                return@post
            ConversationAnalysisReportDialog.show(activity, binding.talker, feature, host)
        }
    }

    private fun addMenuItem(menu: Any, group: Int): MenuItem? = runCatching {
        val target = menu as? Menu ?: return@runCatching null
        target.findItem(clickId)?.let {
            return@runCatching it
        }
        target.add(group, clickId, 0, "群聊分析").also {
            it.icon = AnalysisMenuDrawable(application.resources.displayMetrics.density)
        }
    }
        .getOrNull()

    private fun groupId(menu: Any): Int = runCatching {
        val target = menu as? Menu ?: return@runCatching 0
        (0 until target.size().coerceAtMost(32)).firstNotNullOfOrNull { index ->
            target.getItem(index)?.groupId
        } ?: 0
    }
        .getOrDefault(0)

    private fun resolveNative(value: Any?): Any? {
        if (value == null) return null
        if (value.javaClass.name.startsWith("com.tencent.mm.storage.")) return value
        var type: Class<*>? = value.javaClass
        while (type != null && type != Any::class.java) {
            for (field in type.declaredFields) {
                if (
                    Modifier.isStatic(field.modifiers) ||
                        !field.type.name.startsWith("com.tencent.mm.storage.")
                )
                    continue
                runCatching {
                        field.isAccessible = true
                        field.get(value)
                    }
                    .getOrNull()
                    ?.let {
                        return it
                    }
            }
            type = type.superclass
        }
        type = value.javaClass
        while (type != null && type != Any::class.java) {
            for (method in type.declaredMethods) {
                if (
                    Modifier.isStatic(method.modifiers) ||
                        method.parameterCount != 0 ||
                        !method.returnType.name.startsWith("com.tencent.mm.storage.")
                )
                    continue
                runCatching {
                        method.isAccessible = true
                        method.invoke(value)
                    }
                    .getOrNull()
                    ?.let {
                        return it
                    }
            }
            type = type.superclass
        }
        return null
    }

    private fun readString(owner: Any, getter: String, first: String, second: String): String =
        (runCatching {
                    HostReflection.invoke(HostReflection.findMethod(owner.javaClass, getter), owner)
                        as? String
                }
                .getOrNull())
            .orEmpty()
            .ifBlank {
                runCatching {
                        HostReflection.findField(owner.javaClass, first).get(owner) as? String
                    }
                    .getOrNull()
                    .orEmpty()
            }
            .ifBlank {
                runCatching {
                        HostReflection.findField(owner.javaClass, second).get(owner) as? String
                    }
                    .getOrNull()
                    .orEmpty()
            }

    private fun findActivity(context: android.content.Context): Activity? {
        var current: android.content.Context? = context
        val seen =
            java.util.Collections.newSetFromMap(
                java.util.IdentityHashMap<android.content.Context, Boolean>()
            )
        while (current != null && seen.add(current)) {
            if (current is Activity) return current.takeUnless { it.isFinishing || it.isDestroyed }
            current = (current as? ContextWrapper)?.baseContext
        }
        return null
    }

    private fun clear() {
        byItem.clear()
    }

    override fun close() {
        if (!live.compareAndSet(true, false)) return
        clear()
        main.removeCallbacksAndMessages(null)
        ConversationAnalysisReportDialog.closeForFeature(feature)
    }
}

private class AnalysisMenuDrawable(private val density: Float) : Drawable() {
    private val paint =
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 2f * density
            strokeCap = android.graphics.Paint.Cap.ROUND
        }

    override fun draw(canvas: Canvas) {
        val r = bounds
        paint.color = Color.WHITE
        canvas.drawCircle(r.exactCenterX(), r.exactCenterY() - 4f * density, 5f * density, paint)
        canvas.drawArc(
            r.exactCenterX() - 11f * density,
            r.exactCenterY() - 1f * density,
            r.exactCenterX() + 11f * density,
            r.exactCenterY() + 19f * density,
            190f,
            160f,
            false,
            paint,
        )
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}
