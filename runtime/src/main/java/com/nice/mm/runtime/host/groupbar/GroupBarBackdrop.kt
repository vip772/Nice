package com.nice.mm.runtime.host.groupbar

import android.view.View
import android.os.Looper
import com.nice.mm.core.feature.MonetPalette.Role
import com.nice.mm.runtime.host.monet.MonetUiTheme
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap

/** Hands off the verified native painter when the Nice bar hides, including during transitions. */
internal class GroupBarBackdrop private constructor(
    view: View,
    private val color: Field,
    private val drawColor: Method,
) : AutoCloseable {
    private val target = WeakReference(view)
    private val shared: State
    private var visible = false
    private var closed = false

    init {
        checkMain()
        synchronized(entries) { shared = entries.getOrPut(view) { State() }.also { it.leases++ } }
    }

    fun setVisible(value: Boolean) {
        checkMain()
        if (closed) return
        val view = target.get() ?: return
        val theme = MonetUiTheme.current(view.context)?.takeIf { it.surfaces() }
        if (visible == value && shared.theme === theme) return
        if (visible != value) shared.visible += if (value) 1 else -1
        visible = value
        shared.theme = theme
        reconcile(view, shared)
    }
    override fun close() {
        checkMain()
        if (closed) return
        if (visible) shared.visible--
        shared.leases--
        val view = target.get()
        val oldTheme = shared.theme
        if (shared.leases == 0) shared.theme = null
        try {
            if (view != null) reconcile(view, shared)
        } catch (failure: Throwable) {
            if (visible) shared.visible++
            shared.leases++
            shared.theme = oldTheme
            throw failure
        }
        closed = true
        if (view != null && shared.leases == 0)
            synchronized(entries) { if (entries[view] === shared) entries.remove(view) }
    }
    private fun reconcile(view: View, state: State) {
        try {
            val current = color.getInt(view)
            val original = if (state.applied == current) state.original ?: current else current
            val mapped = state.map(original)
            if (mapped != current) {
                state.internalWrite = true
                try { drawColor.invoke(view, mapped) }
                finally { state.internalWrite = false }
            }
            state.original = if (mapped != original) original else null
            state.applied = if (mapped != original) mapped else null
        } catch (failure: ReflectiveOperationException) {
            throw IllegalStateException("Update verified TaskBar background painter", failure)
        }
    }

    private fun checkMain() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "TaskBar background ownership requires main thread" }
    }

    private class State {
        var leases = 0
        var visible = 0
        var original: Int? = null
        var applied: Int? = null
        var internalWrite = false
        var theme: MonetUiTheme.Colors? = null
        fun map(requested: Int): Int {
            if (visible > 0) return requested and 0x00ffffff
            // 3180 r0.run resolves a07/BW_93 and j7/u; b0.v can vary their alpha.
            return when (requested and 0x00ffffff) {
                0xededed, 0x111111 -> theme?.color(Role.BACKGROUND, requested) ?: requested
                else -> requested
            }
        }
    }
    companion object {
        private val entries = WeakHashMap<View, State>()

        /** Called by the single managed setter modifier; native setDrawColor still runs exactly once. */
        @JvmStatic
        fun intercept(call: GroupBarCall) {
            if (Looper.myLooper() != Looper.getMainLooper()) return
            val view = call.thisObject as? View ?: return
            val state = synchronized(entries) { entries[view] } ?: return
            synchronized(entries) {
                if (state.internalWrite || (state.visible == 0 && state.theme == null)) return
                val requested = call.args.firstOrNull() as? Int ?: return
                val mapped = state.map(requested)
                state.original = if (mapped != requested) requested else null
                state.applied = if (mapped != requested) mapped else null
                call.args[0] = mapped
            }
        }

        /** Resolve the selected build on the install worker and bind the list's actual taskbar. */
        class Contract @JvmOverloads constructor(taskBarClass: Class<*>, modern: Boolean = false) {
            private val bottomId = if (modern) 0x7f0a046c else 0x7f0a0478
            private val bottomClass = Class.forName(
                "com.tencent.mm.plugin.taskbar.ui.TaskBarBottomView", false, taskBarClass.classLoader,
            )
            private val bottomField = taskBarClass.getDeclaredField("y").apply {
                if (type != bottomClass || Modifier.isStatic(modifiers))
                    throw NoSuchFieldException("Unsupported TaskBar bottom layer")
                isAccessible = true
            }
            val drawColor = bottomClass.getDeclaredMethod("setDrawColor", Int::class.javaPrimitiveType).apply {
                if (returnType != Void.TYPE || Modifier.isStatic(modifiers))
                    throw NoSuchMethodException("Unsupported TaskBar draw color setter")
                isAccessible = true
            }
            private val color = bottomClass.getDeclaredField("d").apply {
                if (type != Int::class.javaPrimitiveType || Modifier.isStatic(modifiers))
                    throw NoSuchFieldException("Unsupported TaskBar draw color state")
                isAccessible = true
            }

            fun forTaskBar(taskBar: Any): GroupBarBackdrop? {
                if (taskBar.javaClass != bottomField.declaringClass) return null
                val bottom = bottomField.get(taskBar) as? View ?: return null
                if (bottom.javaClass != bottomClass || bottom.id != bottomId) return null
                return GroupBarBackdrop(bottom, color, drawColor)
            }
        }

    }
}
