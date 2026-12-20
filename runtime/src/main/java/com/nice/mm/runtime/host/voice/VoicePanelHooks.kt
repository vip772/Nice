package com.nice.mm.runtime.host.voice

import android.app.Activity
import android.content.ContextWrapper
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.Looper
import android.view.ContextMenu
import android.view.Menu
import android.view.MenuItem
import android.view.View
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.WeakHashMap

/** Only this profile's single-message menu and left mode switch; never touch the recording view. */
internal class VoicePanelHooks(
    private val feature: FeatureContext,
    loader: ClassLoader,
    profile: HostProfile,
    private val source: VoicePreviewSource,
    private val owner: VoicePanelRuntime,
) {
    private val modern = profile == HostProfile.V8080_3220
    private val footer = Class.forName("com.tencent.mm.pluginsdk.ui.chat.ChatFooter", false, loader)
    private val button = footer.getDeclaredField("q").apply {
        check(type.name == "com.tencent.mm.ui.widget.imageview.WeImageButton" && !Modifier.isStatic(modifiers))
        isAccessible = true
    }
    private val target = footer.getDeclaredField("d").apply {
        check(type == String::class.java && !Modifier.isStatic(modifiers))
        isAccessible = true
    }
    private val mode = footer.getDeclaredMethod("getMode").apply {
        check(returnType == Integer.TYPE && !Modifier.isStatic(modifiers))
    }
    private val viewInfo = HostReflection.findField(View::class.java, "mListenerInfo")
    private val longClick = HostReflection.findField(viewInfo.type, "mOnLongClickListener")
    private val tag = Class.forName("com.tencent.mm.ui.chatting.viewitems." + if (modern) "ws" else "ps", false, loader)
    private val message = tag.getDeclaredMethod("c").apply {
        check(returnType == source.native && !Modifier.isStatic(modifiers))
        isAccessible = true
    }
    private val menuType = Class.forName(if (modern) "ak5.h4" else "kj5.i4", false, loader)
    private val create = Class.forName("com.tencent.mm.ui.chatting.viewitems.o0", false, loader)
        .getDeclaredMethod("a", menuType, View::class.java, ContextMenu.ContextMenuInfo::class.java)
    private val click = Class.forName("com.tencent.mm.ui.chatting.viewitems.r0", false, loader)
        .getDeclaredMethod("onMMMenuItemSelected", MenuItem::class.java, Integer.TYPE)
    private val attached = footer.getDeclaredMethod("onAttachedToWindow")
    private val user = footer.getDeclaredMethod("setUserName", String::class.java)
    private val listeners = WeakHashMap<View, WeakReference<Switch>>()
    private class Selection(val row: WeakReference<View>, val item: WeakReference<MenuItem>, val id: Long)
    private var selection: Selection? = null

    fun install() {
        check(listOf(create, click, attached, user).all { it.returnType == Void.TYPE && !Modifier.isStatic(it.modifiers) })
        feature.modify(create) { call ->
            val result = call.proceed()
            if (onMain()) guarded {
                val previous = selection
                selection = null
                val menu = call.argument(0) as? Menu ?: return@guarded
                val row = call.argument(1) as? View ?: return@guarded
                if (menu.size() > 64) return@guarded
                val voice = voice(row) ?: return@guarded
                val existing = menu.findItem(ID)
                if (existing != null) {
                    if (previous != null && previous.item.get() === existing && previous.row.get() === row &&
                        previous.id == source.messageId(voice)) selection = previous
                    return@guarded
                }
                val group = if (menu.size() == 0) 0 else menu.getItem(0).groupId
                val item = menu.add(group, ID, 0, "Nice收藏")
                try {
                    item.setIcon(Bookmark(row.resources.displayMetrics.density))
                    selection = Selection(WeakReference(row), WeakReference(item), source.messageId(voice))
                } catch (failure: Exception) {
                    if (menu.findItem(ID) === item) menu.removeItem(ID)
                    throw failure
                }
            }
            result
        }
        feature.modify(click) { call ->
            val selected = if (onMain()) selection else null
            val item = call.argument(0) as? MenuItem
            if (selected != null) selection = null
            val result = call.proceed() // preserve native menu teardown and other contributors
            if (selected != null && item != null && item === selected.item.get()) guarded {
                if (item.itemId != ID) return@guarded
                val row = selected.row.get() ?: return@guarded
                val voice = voice(row)?.takeIf { source.messageId(it) == selected.id } ?: return@guarded
                activity(row)?.let { owner.collect(it, voice, selected.id) }
            }
            result
        }
        feature.after(attached) { call -> if (onMain()) guarded { bind(call.receiver() as View) } }
        feature.after(user) { call -> if (onMain()) guarded {
            val view = call.receiver() as View
            owner.changed(view, talker(view))
            if (view.isAttachedToWindow) bind(view)
        } }
    }

    private fun voice(row: View): Any? {
        val value = row.tag ?: return null
        return when {
            tag.isInstance(value) -> HostReflection.invoke(message, value)?.takeIf(source::voice)
            !modern -> source.resolveTag(value)
            else -> null
        }
    }

    private inline fun guarded(action: () -> Unit) {
        if (!owner.active()) return
        try { action() } catch (failure: Exception) { feature.report(failure) }
    }
    private fun onMain() = Looper.myLooper() == Looper.getMainLooper()
    private fun activity(view: View): Activity? {
        var context = view.context
        while (context is ContextWrapper && context !is Activity) {
            val base = context.baseContext ?: return null
            if (base === context) return null
            context = base
        }
        return context as? Activity
    }
    fun talker(view: View) = (target.get(view) as? String)?.takeIf { it.isNotBlank() && it.length <= 512 }
    private fun listener(view: View) = viewInfo.get(view)?.let { longClick.get(it) as? View.OnLongClickListener }

    /** One exact ID lookup for a chat already attached when the feature was enabled. */
    fun recover(activity: Activity) = guarded {
        if (!chat(activity)) return@guarded
        val key = activity.findViewById<View>(if (modern) 2131365990 else 2131365985) ?: return@guarded
        var parent = key.parent
        while (parent is View) {
            if (footer.isInstance(parent)) {
                if (button.get(parent) === key) bind(parent)
                break
            }
            parent = parent.parent
        }
    }
    private fun chat(activity: Activity) = activity.javaClass.name == "com.tencent.mm.ui.LauncherUI" ||
        activity.javaClass.name == "com.tencent.mm.ui.chatting.ChattingUI"

    private fun bind(view: View) {
        val key = button.get(view) as? View ?: return
        val previous = listener(key)
        val old = listeners[key]?.get()
        if (old != null) {
            if (previous === old) return
            key.removeOnAttachStateChangeListener(old)
        }
        if (listeners.size >= 24 && !listeners.containsKey(key)) return
        val hook = Switch(this, view, previous, key.isLongClickable)
        listeners[key] = WeakReference(hook)
        key.setOnLongClickListener(hook)
        key.addOnAttachStateChangeListener(hook)
    }
    private fun open(view: View, key: View): Boolean {
        if (!owner.active() || button.get(view) !== key || !key.isShown || !key.isEnabled ||
            HostReflection.invoke(mode, view) != 1) return false
        val activity = activity(view)?.takeIf(::chat) ?: return false
        val name = talker(view) ?: return false
        return owner.open(activity, view, name)
    }
    private class Switch(hooks: VoicePanelHooks, view: View, val previous: View.OnLongClickListener?, val wasLong: Boolean) :
        View.OnLongClickListener, View.OnAttachStateChangeListener {
        private val ref = WeakReference(hooks)
        private val footer = WeakReference(view)
        override fun onLongClick(key: View): Boolean {
            val hooks = ref.get()
            val view = footer.get()
            if (hooks != null && view != null) {
                try { if (hooks.open(view, key)) return true }
                catch (failure: Exception) { hooks.feature.report(failure) }
            }
            return previous?.onLongClick(key) ?: false
        }
        override fun onViewAttachedToWindow(v: View) = Unit
        override fun onViewDetachedFromWindow(v: View) {
            val hooks = ref.get() ?: return
            footer.get()?.let { hooks.owner.changed(it, null) }
            try { hooks.restore(v, this) } catch (failure: Exception) { hooks.feature.reportCleanup(failure) }
        }
    }
    private fun restore(key: View, hook: Switch) {
        key.removeOnAttachStateChangeListener(hook)
        if (listener(key) === hook) {
            key.setOnLongClickListener(hook.previous)
            key.isLongClickable = hook.wasLong
        }
        if (listeners[key]?.get() === hook) listeners.remove(key)
    }
    fun release(): Boolean {
        selection = null
        for ((key, weak) in listeners.toList()) {
            try { weak.get()?.let { restore(key, it) } ?: listeners.remove(key) }
            catch (failure: Exception) { feature.reportCleanup(failure) }
        }
        return listeners.isEmpty()
    }
    private companion object { const val ID = 0x4E565043 }
}

/** A bookmark with an N, drawn at the native menu item's requested bounds. */
private class Bookmark(density: Float) : Drawable() {
    private val size = (24 * density + .5f).toInt()
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xff12a56d.toInt(); style = Paint.Style.STROKE; strokeWidth = 1.8f
        strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }
    private val mark = Path().apply {
        moveTo(5f, 3f); lineTo(19f, 3f); lineTo(19f, 21f); lineTo(12f, 17f); lineTo(5f, 21f); close()
        moveTo(9f, 13f); lineTo(9f, 7f); lineTo(15f, 13f); lineTo(15f, 7f)
    }
    override fun draw(canvas: Canvas) {
        val save = canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width() / 24f, bounds.height() / 24f)
        canvas.drawPath(mark, pen)
        canvas.restoreToCount(save)
    }
    override fun getIntrinsicHeight() = size
    override fun getIntrinsicWidth() = size
    override fun setAlpha(alpha: Int) { pen.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(filter: ColorFilter?) { pen.colorFilter = filter; invalidateSelf() }
    @Deprecated("Deprecated by Android") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
