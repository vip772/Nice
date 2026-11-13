package com.nice.mm.runtime.host.message

import android.view.View
import android.view.ViewTreeObserver
import java.lang.ref.WeakReference

/** One pending action per view. Like ViewTreeObserver itself, callers must use the UI thread. */
internal class MessageDetailsPreDrawQueue {
    private class Pending(
        val observedView: View,
        var observer: ViewTreeObserver,
        val listener: ViewTreeObserver.OnPreDrawListener
    ) : View.OnAttachStateChangeListener {
        var active = true

        override fun onViewAttachedToWindow(view: View) {
            if (!active) return
            val current = view.viewTreeObserver
            if (observer !== current) {
                if (observer.isAlive) observer.removeOnPreDrawListener(listener)
                // Attachment may already have migrated this listener to the window.
                current.removeOnPreDrawListener(listener)
                current.addOnPreDrawListener(listener)
                observer = current
            }
        }

        override fun onViewDetachedFromWindow(view: View) = Unit
    }

    private val pending = MessageWeakMap<View, WeakReference<Pending>>()

    fun schedule(key: View, observedView: View, action: () -> Unit): Boolean {
        cancel(key)
        val observer = observedView.viewTreeObserver
        if (!observer.isAlive) return false
        lateinit var entry: Pending
        val listener = ViewTreeObserver.OnPreDrawListener {
            // Removal cannot retract a callback already in a dispatch snapshot.
            val current = entry.active && pending[key]?.get() === entry
            removeListener(entry)
            if (current) pending.remove(key)
            if (current) action()
            true
        }
        entry = Pending(observedView, observer, listener)
        pending[key] = WeakReference(entry)
        observedView.addOnAttachStateChangeListener(entry)
        observer.addOnPreDrawListener(listener)
        return true
    }

    fun cancel(key: View) {
        pending[key]?.get()?.let(::removeListener)
        pending.remove(key)
    }

    fun clear() {
        var failure: Throwable? = null
        pending.keys.toList().forEach { key ->
            try { cancel(key) } catch (error: Throwable) {
                if (failure == null) failure = error else failure?.addSuppressed(error)
            }
        }
        failure?.let { throw it }
    }

    private fun removeListener(entry: Pending) {
        entry.active = false
        entry.observedView.removeOnAttachStateChangeListener(entry)
        if (entry.observer.isAlive) entry.observer.removeOnPreDrawListener(entry.listener)
        // Attachment merges the detached view's observer into the window observer,
        // invalidating the original observer while retaining its listeners.
        val currentObserver = entry.observedView.viewTreeObserver
        if (currentObserver !== entry.observer && currentObserver.isAlive) {
            currentObserver.removeOnPreDrawListener(entry.listener)
        }
    }
}

/** Revalidate cached rows once on reattachment, including rows attached without a new bind. */
internal class MessageDetailsAttachQueue {
    private val entries = MessageWeakMap<View, WeakReference<View.OnAttachStateChangeListener>>()
    private val pending = MessageDetailsPreDrawQueue()

    // The action must not strongly capture the row or its children.
    fun observe(view: View, action: (View) -> Unit) {
        cancel(view)
        val entry = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                if (entries[view]?.get() !== this) return
                pending.schedule(view, view) {
                    if (entries[view]?.get() === this) action(view)
                }
            }
            override fun onViewDetachedFromWindow(view: View) {
                if (entries[view]?.get() === this) pending.cancel(view)
            }
        }
        entries[view] = WeakReference(entry)
        view.addOnAttachStateChangeListener(entry)
    }

    fun cancel(view: View) {
        pending.cancel(view)
        entries[view]?.get()?.let(view::removeOnAttachStateChangeListener)
        entries.remove(view)
    }

    fun clear() {
        var failure: Throwable? = null
        entries.keys.toList().forEach { view ->
            try { cancel(view) } catch (error: Throwable) {
                if (failure == null) failure = error else failure?.addSuppressed(error)
            }
        }
        try { pending.clear() } catch (error: Throwable) {
            if (failure == null) failure = error else failure?.addSuppressed(error)
        }
        failure?.let { throw it }
    }
}
