package com.nice.mm.runtime.host.textcolor

import android.content.res.ColorStateList
import java.lang.reflect.Field
import android.os.Handler
import android.os.Looper
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.MessageTextColorSettings
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.KeyedCallbacks
import com.nice.mm.core.lifecycle.ResourceBudget
import java.util.WeakHashMap
import java.util.concurrent.RejectedExecutionException

/** At most two source shader retries per target; no polling, thread or unowned View.post. */
internal class TextColorResources(private val context: FeatureContext) : DeferredCleanup {
    // Same platform metadata already used by Monet. Resolve once on the worker.
    private val stateSpecs: Field = ColorStateList::class.java.getDeclaredField("mStateSpecs").apply { isAccessible = true }
    private val stateColors: Field = ColorStateList::class.java.getDeclaredField("mColors").apply { isAccessible = true }
    fun accepts(colors: ColorStateList): Boolean {
        val states = stateSpecs.get(colors) as? Array<*> ?: return false
        val values = stateColors.get(colors) as? IntArray ?: return false
        if (states.size != values.size || states.size > 32) return false
        var terms = 0
        for (state in states) {
            terms += (state as? IntArray)?.size ?: return false
            if (terms > 64) return false
        }
        return true
    }
    private val handler = Handler(Looper.getMainLooper())
    private val dispatcher = object : KeyedCallbacks.Dispatcher {
        override fun enqueue(callback: Runnable, delayMillis: Long) = handler.postDelayed(callback, delayMillis)
        override fun remove(callback: Runnable) = handler.removeCallbacks(callback)
    }
    @Volatile private var closed = false
    private val updates = KeyedCallbacks(dispatcher, UPDATE_BUDGET, MessageTextColorSettings.ID,
        256, { !closed && context.isActive() }, context::report)
    private val cleanup = KeyedCallbacks(dispatcher, CLEANUP_BUDGET, MessageTextColorSettings.ID,
        1, { true }, context::report)
    fun post(key: String, action: () -> Unit) = updates.post(key, 0, action)
    fun cancel(key: String) = updates.cancel(key)
    fun stopUpdates() { closed = true; updates.close() }
    fun cleanup(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action()
        else if (!cleanup.post("restore", 0, action)) throw RejectedExecutionException("Text color cleanup capacity")
    }
    fun drained() = updates.outstandingCount() == 0 && cleanup.outstandingCount() == 0
    override fun close() = stopUpdates()
    override fun cleanupComplete() = drained()
    companion object {
        // Static budgets include cleanup failures/old generations; reopening cannot bypass them.
        private val UPDATE_BUDGET = ResourceBudget(256, 256, 1)
        private val CLEANUP_BUDGET = ResourceBudget(1, 1, 1)
    }
}

/** Admission rejects new entries without evicting restoration obligations. */
internal class TextColorWeakMap<K, V>(private val capacity: Int) : WeakHashMap<K, V>() {
    override fun put(key: K, value: V): V? {
        if (!containsKey(key) && size >= capacity) throw RejectedExecutionException("Text color state capacity")
        return super.put(key, value)
    }
}
