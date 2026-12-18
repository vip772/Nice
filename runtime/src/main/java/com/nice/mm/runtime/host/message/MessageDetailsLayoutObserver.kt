package com.nice.mm.runtime.host.message

import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView
import java.lang.ref.WeakReference

/** UI-thread only. Actions receive current views; callers must not capture root/label in them. */
internal class MessageDetailsLayoutObserver {
    private val entries = MessageWeakMap<View, WeakReference<Entry>>()

    fun observe(root: View, label: TextView, action: (View, TextView) -> Unit) {
        val existing = entries[root]?.get()
        if (existing != null && existing.label.get() === label) {
            existing.action = action
            return
        }
        cancel(root)
        val entry = Entry(root, label, action)
        entries[root] = WeakReference(entry)
        root.addOnAttachStateChangeListener(entry)
        if (root.isAttachedToWindow) entry.onViewAttachedToWindow(root)
    }

    fun cancel(root: View) {
        entries[root]?.get()?.dispose()
        entries.remove(root)
    }

    fun clear() {
        var failure: Throwable? = null
        entries.keys.toList().forEach { root ->
            try { cancel(root) } catch (error: Throwable) {
                if (failure == null) failure = error else failure!!.addSuppressed(error)
            }
        }
        failure?.let { throw it }
    }

    private inner class Entry(
        root: View,
        label: TextView,
        var action: (View, TextView) -> Unit
    ) : View.OnAttachStateChangeListener, ViewTreeObserver.OnGlobalLayoutListener,
        ViewTreeObserver.OnPreDrawListener {
        val root = WeakReference(root)
        val label = WeakReference(label)
        private var observer = WeakReference<ViewTreeObserver>(null)
        private var active = true
        private var callback: Runnable? = null
        private var posted = false
        private var geometry: Geometry? = null

        private var layoutDirty = false

        // Coalesce all layout notifications in a frame. Sample after the host layout
        // listeners, and keep hierarchy writes outside the draw traversal.
        override fun onGlobalLayout() { layoutDirty = true }
        override fun onPreDraw(): Boolean {
            if (!layoutDirty || posted || callback == null) return true
            layoutDirty = false
            val view = root.get() ?: run { dispose(); return true }
            val text = label.get() ?: run { cancel(view); return true }
            if (!isCurrent(view) || !view.isAttachedToWindow) return true
            val snapshot = geometry
            if (snapshot == null || snapshot.differs(view, text, commit = false)) schedule()
            return true
        }

        override fun onViewAttachedToWindow(view: View) {
            if (!isCurrent(view)) return
            removeObserver()
            val current = view.viewTreeObserver
            if (current.isAlive) {
                // A detached observer may already have been merged into the new window.
                unregister(current)
                current.addOnGlobalLayoutListener(this)
                current.addOnPreDrawListener(this)
                observer = WeakReference(current)
            }
            cancelPending()
            callback = object : Runnable {
                override fun run() {
                    if (callback !== this || !posted) return
                    posted = false
                    layoutDirty = false
                    recheck()
                }
            }
            schedule()
        }

        override fun onViewDetachedFromWindow(view: View) {
            removeObserver()
            cancelPending()
        }

        private fun isCurrent(view: View): Boolean = active && entries[view]?.get() === this

        private fun schedule() {
            val view = root.get() ?: run { dispose(); return }
            val task = callback ?: return
            if (posted || !isCurrent(view) || !view.isAttachedToWindow) return
            posted = true
            if (!view.post(task)) posted = false
        }
        private fun recheck() {
            val view = root.get() ?: run { dispose(); return }
            if (!isCurrent(view) || !view.isAttachedToWindow) return
            val text = label.get() ?: run { cancel(view); return }
            val snapshot = geometry ?: Geometry().also { geometry = it }
            if (snapshot.differs(view, text, commit = true)) action(view, text)
        }
        private fun cancelPending() {
            val task = callback
            callback = null
            layoutDirty = false
            geometry = null
            if (posted && task != null) root.get()?.removeCallbacks(task)
            posted = false
        }
        private fun unregister(tree: ViewTreeObserver) {
            tree.removeOnGlobalLayoutListener(this)
            tree.removeOnPreDrawListener(this)
        }
        private fun removeObserver() {
            val saved = observer.get()
            if (saved?.isAlive == true) unregister(saved)
            val current = root.get()?.viewTreeObserver
            if (current !== saved && current?.isAlive == true) unregister(current)
            observer.clear()
        }

        fun dispose() {
            active = false
            cancelPending()
            removeObserver()
            root.get()?.removeOnAttachStateChangeListener(this)
            // Release arbitrary callback captures immediately even if a dispatch snapshot retains us.
            action = { _, _ -> }
        }
    }

    /** Each node retains its view/parent identity pair and a geometry signature.
     * At 256 rows and 257 samples per row the arrays hold at most 1,052,672 bytes. */
    private class Geometry {
        private var values = LongArray(16)
        private var size = 0
        private var cursor = 0
        private var remaining = 0
        private var changed = false

        private var writing = false

        fun differs(root: View, label: TextView, commit: Boolean): Boolean {
            writing = commit
            cursor = 0
            remaining = MAX_NODES
            changed = false
            record(root, 0)
            // The label may be outside the depth-limited subtree or have been removed.
            remaining = 1
            record(label, 4)
            if (cursor != size) changed = true
            if (writing) size = cursor
            return changed
        }

        private fun add(value: Long) {
            if (cursor >= size || values[cursor] != value) {
                changed = true
                if (writing) {
                    if (cursor == values.size) values = values.copyOf(minOf(values.size * 2, MAX_VALUES))
                    values[cursor] = value
                }
            }
            cursor++
        }

        private fun record(view: View, depth: Int) {
            remaining--
            add((System.identityHashCode(view).toLong() shl 32) or
                (System.identityHashCode(view.parent).toLong() and 0xffffffffL))
            val group = if (depth < 4) view as? ViewGroup else null
            val count = group?.childCount ?: -1
            var shape = mix(OFFSET, view.visibility)
            shape = mix(shape, view.left)
            shape = mix(shape, view.top)
            shape = mix(shape, view.right)
            shape = mix(shape, view.bottom)
            shape = mix(shape, view.minimumHeight)
            shape = mix(shape, view.layoutParams?.height ?: 0)
            shape = mix(shape, java.lang.Float.floatToIntBits(view.alpha))
            add(mix(shape, count))
            if (group != null) {
                for (index in 0 until count) {
                    if (remaining == 0 || changed && !writing) break
                    record(group.getChildAt(index), depth + 1)
                }
            }
        }

        private companion object {
            const val MAX_NODES = 256
            const val MAX_VALUES = (MAX_NODES + 1) * 2
            const val OFFSET = -3750763034362895579L
            fun mix(previous: Long, value: Int): Long = (previous xor (value.toLong() and 0xffffffffL)) * 1099511628211L
        }
    }
}
