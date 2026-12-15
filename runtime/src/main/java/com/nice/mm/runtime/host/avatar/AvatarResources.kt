package com.nice.mm.runtime.host.avatar

import android.os.Handler
import android.os.Looper
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.KeyedCallbacks
import com.nice.mm.core.lifecycle.ResourceBudget
import java.util.WeakHashMap
import java.util.concurrent.RejectedExecutionException

/** One coalesced UI flush and one cleanup dispatch; retired generations keep their slots. */
internal class AvatarResources(private val feature: FeatureContext) : DeferredCleanup {
    private val handler = Handler(Looper.getMainLooper())
    private val dispatcher = object : KeyedCallbacks.Dispatcher {
        override fun enqueue(callback: Runnable, delayMillis: Long) = handler.postDelayed(callback, delayMillis)
        override fun remove(callback: Runnable) = handler.removeCallbacks(callback)
    }
    @Volatile private var closed = false
    private val updates = KeyedCallbacks(dispatcher, UPDATE_BUDGET, "custom_friend_avatar", 2,
        { !closed && feature.isActive() }, feature::report)
    private val cleanup = KeyedCallbacks(dispatcher, CLEANUP_BUDGET, "custom_friend_avatar", 1,
        { true }, feature::reportCleanup)

    fun update(key: String = "refresh", action: () -> Unit): Boolean = updates.post(key, 0, action)
    fun restore(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action()
        else if (!cleanup.post("restore", 0, action)) {
            throw RejectedExecutionException("Avatar cleanup capacity")
        }
    }
    override fun close() { closed = true; updates.close() }
    override fun cleanupComplete(): Boolean = updates.outstandingCount() == 0 && cleanup.outstandingCount() == 0

    companion object {
        private val UPDATE_BUDGET = ResourceBudget(2, 2, 1)
        private val CLEANUP_BUDGET = ResourceBudget(1, 1, 1)
    }
}

/** Never evict a live restoration obligation merely to admit another avatar. */
internal class AvatarWeakMap<K, V>(private val capacity: Int) : WeakHashMap<K, V>() {
    override fun put(key: K, value: V): V? {
        if (!containsKey(key) && size >= capacity) throw RejectedExecutionException("Avatar weak state capacity")
        return super.put(key, value)
    }
}
