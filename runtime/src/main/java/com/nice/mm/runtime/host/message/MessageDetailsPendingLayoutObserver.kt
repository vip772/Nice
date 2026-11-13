package com.nice.mm.runtime.host.message

import android.view.View
import android.view.ViewTreeObserver
import java.lang.ref.WeakReference

/** Keeps a failed card bind pending until the host row receives a usable layout. */
internal class MessageDetailsPendingLayoutObserver {
    private val entries = MessageWeakMap<View, WeakReference<Entry>>()

    fun observe(root: View, action: () -> Boolean) {
        entries[root]?.get()?.let {
            it.updateAction(action)
            return
        }
        val entry = Entry(root, action)
        entries[root] = WeakReference(entry)
        root.addOnAttachStateChangeListener(entry)
        if (root.isAttachedToWindow) entry.attach(root)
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
        private val root: View,
        private var action: () -> Boolean
    ) : View.OnAttachStateChangeListener, ViewTreeObserver.OnGlobalLayoutListener {
        private var observer: ViewTreeObserver? = null
        private var active = true
        private var posted = false
        private var polling = false
        // Poll briefly for initial measurement; afterwards only real layout/attach
        // events may retry. An unsupported holder must not spin every 32 ms forever.
        private var pollsRemaining = 8
        private val poll = Runnable { onPoll() }
        private val bind = Runnable {
            posted = false
            if (active && entries[root]?.get() === this && root.isAttachedToWindow) {
                if (action()) cancel(root) else schedulePoll()
            }
        }

        fun updateAction(next: () -> Boolean) { action = next }
        fun attach(view: View) {
            if (!active) return
            removeObserver()
            val current = view.viewTreeObserver
            if (current.isAlive) {
                current.addOnGlobalLayoutListener(this)
                observer = current
            }
            schedulePoll()
        }
        override fun onViewAttachedToWindow(view: View) = attach(view)
        override fun onViewDetachedFromWindow(view: View) {
            removeObserver()
            stopPoll()
            root.removeCallbacks(bind)
            posted = false
        }
        override fun onGlobalLayout() = scheduleAction()

        private fun scheduleAction() {
            if (!active || entries[root]?.get() !== this || !root.isAttachedToWindow || posted) return
            posted = true
            val accepted = root.post(bind)
            // 投递被拒必须让 posted 归位：否则该行后续 globalLayout 全部被这里早退挡掉。
            if (!accepted) posted = false
        }

        private fun schedulePoll() {
            if (!active || entries[root]?.get() !== this || !root.isAttachedToWindow || polling || pollsRemaining <= 0) return
            pollsRemaining--
            polling = true
            if (!root.postDelayed(poll, 32L)) {
                // 被拒时 polling 必须归位，否则后续 schedulePoll 永久早退；轮询次数已经扣掉，不重来。
                polling = false
            }
        }

        private fun onPoll() {
            polling = false
            if (!active || entries[root]?.get() !== this || !root.isAttachedToWindow) return
            scheduleAction()
            if (entries[root]?.get() === this) schedulePoll()
        }

        private fun stopPoll() {
            if (polling) root.removeCallbacks(poll)
            polling = false
        }

        private fun removeObserver() {
            observer?.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(this)
            val current = root.viewTreeObserver
            if (current !== observer && current.isAlive) current.removeOnGlobalLayoutListener(this)
            observer = null
        }

        fun dispose() {
            active = false
            action = { true }
            root.removeCallbacks(bind)
            posted = false
            stopPoll()
            removeObserver()
            root.removeOnAttachStateChangeListener(this)
            action = { true }
        }
    }
}
