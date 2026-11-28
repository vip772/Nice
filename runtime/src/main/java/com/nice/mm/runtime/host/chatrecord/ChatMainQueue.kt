package com.nice.mm.runtime.host.chatrecord

import android.os.Handler
import android.os.Looper
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.lifecycle.KeyedCallbacks
import com.nice.mm.core.lifecycle.ResourceBudget

/** Bounded main-thread platform adapter, shared implementation but isolated owner partitions. */
internal class ChatMainQueue(private val feature: FeatureContext, private val active: () -> Boolean) {
    private val handler = Handler(Looper.getMainLooper())
    private val dispatcher = object : KeyedCallbacks.Dispatcher {
        override fun enqueue(callback: Runnable, delayMillis: Long) = handler.postDelayed(callback, delayMillis)
        override fun remove(callback: Runnable) = handler.removeCallbacks(callback)
    }
    private val updates = KeyedCallbacks(dispatcher, BUDGET, feature.id(), 19, active, feature::report)
    private val cleanup = KeyedCallbacks(dispatcher, BUDGET, feature.id(), 1, { true }, feature::report)
    fun post(key: String, block: () -> Unit) = updates.post(key, 0, block)
    fun cancel(key: String) = updates.cancel(key)
    fun stop() = updates.close()
    fun cleanup(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block()
        else check(cleanup.post("cleanup", 0, block)) { "Chat cleanup queue rejected" }
    }
    fun idle() = updates.outstandingCount() == 0 && cleanup.outstandingCount() == 0
    companion object {
        private val BUDGET = ResourceBudget(mapOf("input_hint" to 20L, "edit_message" to 20L))
    }
}
