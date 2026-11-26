package com.nice.mm.runtime.host.homecolor
import android.content.res.ColorStateList
import android.os.Handler
import android.os.Looper
import android.view.View
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.HomeTextColorSettings
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.KeyedCallbacks
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.runtime.platform.HostRecoverySignals
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.concurrent.RejectedExecutionException

/** Source one-shot posts, coalesced and charged across generations; no thread, timer or polling. */
internal class HomeTextColorResources(private val context: FeatureContext) : DeferredCleanup {
    private val handler = Handler(Looper.getMainLooper())
    private val cleanupToken = HostRecoverySignals.uiCleanupToken()
    private val stateSpecs = ColorStateList::class.java.getDeclaredField("mStateSpecs").apply { isAccessible = true }
    private val stateColors = ColorStateList::class.java.getDeclaredField("mColors").apply { isAccessible = true }
    private val identities = HomeColorWeakMap<View, Long>(512)
    private var nextIdentity = 0L
    @Volatile private var closed = false
    var cleanupReady: () -> Boolean = { false }
    private val dispatcher = object : KeyedCallbacks.Dispatcher {
        override fun enqueue(callback: Runnable, delayMillis: Long) = handler.postDelayed(callback, delayMillis)
        override fun remove(callback: Runnable) = handler.removeCallbacks(callback)
    }
    private val cleanupDispatcher = object : KeyedCallbacks.Dispatcher {
        private var original: Runnable? = null
        private var queued: Runnable? = null
        override fun enqueue(callback: Runnable, delayMillis: Long): Boolean {
            val wrapper = Runnable {
                callback.run()
                if (cleanupReady()) HostRecoverySignals.uiCleanupCompleted(cleanupToken)
            }
            original = callback
            queued = wrapper
            return handler.postDelayed(wrapper, delayMillis)
        }
        override fun remove(callback: Runnable) {
            if (original === callback) queued?.let(handler::removeCallbacks)
        }
    }
    private val updates = KeyedCallbacks(dispatcher, UPDATE_BUDGET, HomeTextColorSettings.ID,
        512, { !closed && context.isActive() }, { error -> context.report(error); context.abortInstallation() })
    private val cleanup = KeyedCallbacks(cleanupDispatcher, CLEANUP_BUDGET, HomeTextColorSettings.ID,
        1, { true }, context::report)
    fun accepts(colors: ColorStateList): Boolean {
        val specs = stateSpecs.get(colors) as? Array<*> ?: return false
        val values = stateColors.get(colors) as? IntArray ?: return false
        if (specs.size != values.size || specs.size > 32) return false
        var terms = 0
        for (state in specs) {
            terms += (state as? IntArray)?.size ?: return false
            if (terms > 64) return false
        }
        return true
    }
    fun post(key: String, action: () -> Unit) {
        if (!updates.post(key, 0, action)) throw RejectedExecutionException("Homepage update capacity")
    }
    fun post(view: View, lane: String, action: (View) -> Unit) {
        val identity = synchronized(identities) { identities.getOrPut(view) { ++nextIdentity } }
        val reference = WeakReference(view)
        post("$lane:$identity") { reference.get()?.let(action) }
    }
    fun stopUpdates() {
        closed = true
        updates.close()
        synchronized(identities) { identities.clear() }
    }
    fun cleanup(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action()
        else if (!cleanup.post("restore", 0, action)) throw RejectedExecutionException("Homepage cleanup capacity")
    }
    fun drained() = updates.outstandingCount() == 0 && cleanup.outstandingCount() == 0
    override fun close() = stopUpdates()
    override fun cleanupComplete() = drained()
    private companion object {
        // Static owner budgets include queued/running callbacks and old generations until actual exit.
        val UPDATE_BUDGET = ResourceBudget(512, 512, 1)
        val CLEANUP_BUDGET = ResourceBudget(1, 1, 1)
    }
}

/** Never evict a live restore obligation to admit a new row. */
internal class HomeColorWeakMap<K, V>(private val capacity: Int) : WeakHashMap<K, V>() {
    override fun put(key: K, value: V): V? {
        if (!containsKey(key) && size >= capacity) throw RejectedExecutionException("Homepage state capacity")
        return super.put(key, value)
    }
}