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
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier

internal class ConversationAnalysisMenuRuntime(
    private val feature: FeatureContext,
    private val application: Application,
    private val host: AnalysisHostApi,
) : AutoCloseable {
    private data class Binding(val talker: String, val activity: WeakReference<Activity>, val item: WeakReference<MenuItem>)

    private val live = java.util.concurrent.atomic.AtomicBoolean(true)
    @Volatile private var binding: Binding? = null
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val clickId = 0x4843414f

    fun install() {
        val loader = application.classLoader
        val modern = feature.hostProfile() == HostProfile.V8080_3220
        val tag = if (modern) ModernTag(loader) else null
        val createOwner = Class.forName("com.tencent.mm.ui.chatting.viewitems.o0", false, loader)
        val clickOwner = Class.forName("com.tencent.mm.ui.chatting.viewitems.r0", false, loader)
        val create =
            createOwner
                .getDeclaredMethod(
                    "a",
                    Class.forName(if (modern) "ak5.h4" else "kj5.i4", false, loader),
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
                !Modifier.isStatic(click.modifiers) &&
                !Modifier.isAbstract(create.modifiers) && !Modifier.isAbstract(click.modifiers)
        )
        feature.modify(create) { call ->
            val result = call.proceed()
            if (live.get() && feature.isActive && ConversationAnalysisRuntimeConfig.enabled()) {
                try { addMenu(call.argument(0), call.argument(1) as? View, tag) }
                catch (failure: Exception) { feature.report(failure) }
            }
            result
        }
        feature.modify(click) { call ->
            val item = call.argument(0) as? MenuItem
            val current = binding
            if (live.get() && feature.isActive && item?.itemId == clickId && current != null && current.item.get() === item) {
                clickItem(current)
                null
            } else call.proceed()
        }
    }

    /** 3220's owner reads ws.c() from the anchor. Never probe unrelated getters on the UI thread. */
    private class ModernTag(loader: ClassLoader) {
        private val wrapper = Class.forName("com.tencent.mm.ui.chatting.viewitems.ws", false, loader)
        private val message = Class.forName("com.tencent.mm.storage.f9", false, loader)
        private val getter = wrapper.getDeclaredMethod("c").apply {
            check(returnType == message && !Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers))
            isAccessible = true
        }
        private val talker = HostReflection.findField(message, "field_talker").apply {
            check(type == String::class.java && !Modifier.isStatic(modifiers))
        }
        fun room(value: Any?): String? {
            if (!wrapper.isInstance(value)) return null
            val row = HostReflection.invoke(getter, value) ?: return null
            return talker.get(row) as? String
        }
    }

    private fun addMenu(menu: Any?, row: View?, tag: ModernTag?) {
        val previous = binding?.item?.get()
        clear()
        if (menu !is Menu || row == null || !feature.isActive) return
        val talker = if (tag != null) tag.room(row.tag) ?: return else {
            val native = resolveNative(row.tag) ?: return
            readString(native, "getTalker", "field_talker", "talker")
        }
        if (talker.length > 512 || !(talker.endsWith("@chatroom") || talker.endsWith("@im.chatroom"))) return
        val activity = findActivity(row.context) ?: return
        val existing = menu.findItem(clickId)
        if (existing != null && existing !== previous) return
        val item = existing ?: addMenuItem(menu, groupId(menu)) ?: return
        binding = Binding(talker, WeakReference(activity), WeakReference(item))
    }

    private fun clickItem(binding: Binding) {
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

    private fun addMenuItem(menu: Menu, group: Int): MenuItem? = runCatching {
        menu.add(group, clickId, 0, "群聊分析").also {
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
        binding = null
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
