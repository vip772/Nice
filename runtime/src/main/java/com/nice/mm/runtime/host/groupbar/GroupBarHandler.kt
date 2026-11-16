package com.nice.mm.runtime.host.groupbar

import android.os.Handler
import android.os.Looper
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.KeyedCallbacks
import com.nice.mm.core.lifecycle.ResourceBudget
import java.util.IdentityHashMap

/** One bounded main-thread queue per generation; cleanup keeps its permit until callbacks exit. */
internal class GroupBarHandler(private val context: FeatureContext) : DeferredCleanup {
    private val handler = Handler(Looper.getMainLooper())
    private val keys = IdentityHashMap<Runnable, String>()
    private var sequence = 0L
    private val callbacks =
        KeyedCallbacks(
            object : KeyedCallbacks.Dispatcher {
                override fun enqueue(callback: Runnable, delayMillis: Long) =
                    handler.postDelayed(callback, delayMillis)

                override fun remove(callback: Runnable) = handler.removeCallbacks(callback)
            },
            CALLBACKS,
            context.id(),
            64,
            context::isActive,
            context::report,
        )

    init {
        context.own(this)
    }

    fun post(action: () -> Unit) = post(Runnable(action))

    fun post(action: Runnable) = postDelayed(action, 0)

    fun postDelayed(action: () -> Unit, delay: Long) = postDelayed(Runnable(action), delay)

    fun postDelayed(action: Runnable, delay: Long): Boolean {
        val key = synchronized(keys) { keys.getOrPut(action) { (++sequence).toString() } }
        val accepted =
            callbacks.post(key, delay) {
                synchronized(keys) { keys.remove(action) }
                action.run()
            }
        if (!accepted) synchronized(keys) { keys.remove(action) }
        return accepted
    }

    fun removeCallbacks(action: Runnable) {
        synchronized(keys) { keys.remove(action) }?.let(callbacks::cancel)
    }

    fun removeCallbacksAndMessages(@Suppress("UNUSED_PARAMETER") token: Any?) {
        val pending = synchronized(keys) { keys.values.toList().also { keys.clear() } }
        pending.forEach(callbacks::cancel)
    }

    override fun close() {
        callbacks.close()
        synchronized(keys) { keys.clear() }
    }

    override fun cleanupComplete() = callbacks.outstandingCount() == 0

    companion object {
        private val CALLBACKS = ResourceBudget(128, 128, 1)
    }
}
