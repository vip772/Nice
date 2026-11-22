package com.nice.mm.runtime.host.groupbar

import android.view.View
import android.os.Looper
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap

/** Keeps only the native background painter transparent while the Nice bar is visible. */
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
        if (closed || visible == value) return
        val view = target.get() ?: return
        visible = value
        val state = shared
        if (value) state.visible++ else state.visible--
        if (value) {
            apply(view, state)
            return
        }
        restore(view, state)
        if (state.leases == 0 && state.visible == 0)
            synchronized(entries) { if (entries[view] === state) entries.remove(view) }
    }

    override fun close() {
        checkMain()
        if (closed) return
        setVisible(false)
        closed = true
        val view = target.get() ?: return
        val state = shared
        state.leases--
        if (state.leases == 0 && state.visible == 0) {
            restore(view, state)
            synchronized(entries) { if (entries[view] === state) entries.remove(view) }
        }
    }

    private fun apply(view: View, state: State) {
        try {
            val current = color.getInt(view)
            if (state.applied == current) return
            val prior = state.applied
            if (prior == null || current != prior) state.original = current
            val transparent = current and 0x00ffffff
            state.applied = transparent
            // Route this write through the one verified FeatureContext hook; it calls native once.
            state.internalWrite = true
            try { drawColor.invoke(view, current) }
            finally { state.internalWrite = false }
            if (color.getInt(view) == transparent) view.invalidate()
        } catch (failure: ReflectiveOperationException) {
            throw IllegalStateException("Apply verified TaskBar background transparency", failure)
        }
    }

    private fun restore(view: View, state: State) {
        if (state.visible != 0) return
        val original = state.original ?: return
        try {
            val current = color.getInt(view)
            if (state.applied != null && current == state.applied) {
                drawColor.invoke(view, original)
                if (color.getInt(view) == original) view.invalidate()
            }
            state.original = null
            state.applied = null
        } catch (failure: ReflectiveOperationException) {
            throw IllegalStateException("Restore verified TaskBar background painter", failure)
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
                if (state.visible <= 0) return
                val requested = call.args.firstOrNull() as? Int ?: return
                if (!state.internalWrite && state.applied != requested) state.original = requested
                val transparent = requested and 0x00ffffff
                state.applied = transparent
                call.args[0] = transparent
            }
        }

        /** Resolve the exact 3180 contract on the install worker and bind a list's actual taskbar. */
        class Contract(taskBarClass: Class<*>) {
            private val bottomClass = Class.forName(
                "com.tencent.mm.plugin.taskbar.ui.TaskBarBottomView", false, taskBarClass.classLoader,
            )
            private val bottomField = taskBarClass.getDeclaredField("y").apply {
                if (type != bottomClass || Modifier.isStatic(modifiers))
                    throw NoSuchFieldException("Unsupported TaskBar bottom layer")
                isAccessible = true
            }
            private val drawColor = bottomClass.getDeclaredMethod("setDrawColor", Int::class.javaPrimitiveType).apply {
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
                if (bottom.javaClass != bottomClass || bottom.id != 0x7f0a0478) return null
                return GroupBarBackdrop(bottom, color, drawColor)
            }
        }

    }
}
