package com.nice.mm.runtime.host.quickread

import android.os.Handler
import android.os.Looper
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.KeyedCallbacks
import com.nice.mm.core.lifecycle.ResourceBudget

/** One result and one deferred view cleanup; both retain their permits until actual exit. */
internal class QuickReadCallbacks(feature: FeatureContext) : DeferredCleanup {
    private val handler = Handler(Looper.getMainLooper())
    private val dispatcher =
        object : KeyedCallbacks.Dispatcher {
            override fun enqueue(callback: Runnable, delayMillis: Long) =
                handler.postDelayed(callback, delayMillis)

            override fun remove(callback: Runnable) = handler.removeCallbacks(callback)
        }
    private val results =
        KeyedCallbacks(dispatcher, RESULTS, feature.id(), 1, feature::isActive, feature::report)
    private val cleanup =
        KeyedCallbacks(dispatcher, CLEANUP, feature.id(), 1, { true }, feature::report)

    fun result(action: Runnable) = results.post("result", 0, action)

    fun cleanup(action: Runnable): Boolean = cleanup.post("detach", 0, action)

    override fun close() = results.close()

    override fun cleanupComplete() =
        results.outstandingCount() == 0 && cleanup.outstandingCount() == 0

    private companion object {
        val RESULTS = ResourceBudget(2, 2, 1)
        val CLEANUP = ResourceBudget(1, 1, 1)
    }
}
