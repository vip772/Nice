package com.nice.mm.runtime.host.redpacketdetails

import android.os.Handler
import android.os.Looper
import android.view.View
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.lifecycle.KeyedCallbacks
import com.nice.mm.core.lifecycle.ResourceBudget
import java.lang.ref.WeakReference
import java.util.IdentityHashMap

/** Preserve View.post's attachment ordering without leaving an unowned row callback behind. */
internal class RedPacketDetailsQueue(private val context: FeatureContext, active: () -> Boolean) {
    private data class Dispatch(val view: WeakReference<View>, val wrapper: Runnable)
    private val targets = IdentityHashMap<Runnable, Dispatch>()
    private var enqueueTarget: View? = null // Only during synchronous main-thread enqueue.
    private val handler = Handler(Looper.getMainLooper())
    private val updates = KeyedCallbacks(object : KeyedCallbacks.Dispatcher {
        override fun enqueue(callback: Runnable, delayMillis: Long): Boolean {
            val view = checkNotNull(enqueueTarget)
            val wrapper = Runnable {
                synchronized(targets) { targets.remove(callback) }
                callback.run()
            }
            synchronized(targets) { targets[callback] = Dispatch(WeakReference(view), wrapper) }
            return try { view.post(wrapper).also { if (!it) synchronized(targets) { targets.remove(callback) } } }
            catch (failure: RuntimeException) { synchronized(targets) { targets.remove(callback) }; throw failure }
        }
        override fun remove(callback: Runnable) {
            val dispatch = synchronized(targets) { targets.remove(callback) } ?: return
            dispatch.view.get()?.removeCallbacks(dispatch.wrapper)
        }
    }, BUDGET, context.id(), 128, active, context::reportCleanup)
    private val cleanup = KeyedCallbacks(object : KeyedCallbacks.Dispatcher {
        override fun enqueue(callback: Runnable, delayMillis: Long) = handler.post(callback)
        override fun remove(callback: Runnable) = handler.removeCallbacks(callback)
    }, BUDGET, context.id(), 1, { true }, context::reportCleanup)
    fun post(key: String, view: View, action: () -> Unit): Boolean {
        check(Looper.myLooper() == Looper.getMainLooper())
        enqueueTarget = view
        return try { updates.post(key, 0, action) } finally { enqueueTarget = null }
    }
    fun cancel(key: String) = updates.cancel(key)
    fun stop() = updates.close()
    fun cleanup(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action()
        else check(cleanup.post("restore", 0, action)) { "Red packet details cleanup rejected" }
    }
    fun idle() = updates.outstandingCount() == 0 && cleanup.outstandingCount() == 0
    companion object { private val BUDGET = ResourceBudget(mapOf("red_packet_details" to 129L)) }
}
