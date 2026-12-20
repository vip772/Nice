package com.nice.mm.runtime.host.voice

import android.os.Handler
import android.os.Looper
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.VoicePreviewSettings
import com.nice.mm.core.feature.VoiceToTextSettings
import com.nice.mm.core.lifecycle.KeyedCallbacks
import com.nice.mm.core.lifecycle.ResourceBudget


/** Three business callbacks plus one cleanup slot per feature, retained until actual exit. */
internal class VoiceMainQueue(feature: FeatureContext, active: () -> Boolean, afterCleanup: (() -> Unit)? = null) {
    private val handler = Handler(Looper.getMainLooper())
    private val dispatcher = object : KeyedCallbacks.Dispatcher {
        override fun enqueue(callback: Runnable, delayMillis: Long) = handler.postDelayed(callback, delayMillis)
        override fun remove(callback: Runnable) = handler.removeCallbacks(callback)
    }
    private val updates = KeyedCallbacks(dispatcher, CALLBACKS, feature.id(), 3, active, feature::reportCleanup)
    // Only the player requests a control retry after its cleanup slot actually exits.
    private val cleanupDispatcher = if (afterCleanup == null) dispatcher else object : KeyedCallbacks.Dispatcher {
        private var queued: Pair<Runnable, Runnable>? = null
        override fun enqueue(callback: Runnable, delayMillis: Long): Boolean {
            val wrapper = Runnable { try { callback.run() } finally { afterCleanup() } }
            queued = callback to wrapper
            if (dispatcher.enqueue(wrapper, delayMillis)) return true
            queued = null
            return false
        }
        override fun remove(callback: Runnable) {
            val entry = queued ?: return
            if (entry.first !== callback) return
            queued = null
            dispatcher.remove(entry.second)
        }
    }
    private val cleanup = KeyedCallbacks(cleanupDispatcher, CALLBACKS, feature.id(), 1, { true }, feature::reportCleanup)
    fun post(key: String, delay: Long = 0, action: () -> Unit) = updates.post(key, delay, action)
    fun cancel(key: String) = updates.cancel(key)
    fun stop() = updates.close()
    fun cleanup(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action()
        else check(cleanup.post("cleanup", 0, action)) { "Voice cleanup queue rejected" }
    }
    fun idle() = updates.outstandingCount() == 0 && cleanup.outstandingCount() == 0
    companion object {
        private val CALLBACKS = ResourceBudget(mapOf(VoiceToTextSettings.ID to 4L, VoicePreviewSettings.ID to 4L,
            com.nice.mm.core.feature.VoicePanelSettings.ID to 4L,
            com.nice.mm.core.feature.VoicePlaybackTakeoverSettings.ID to 4L,
            com.nice.mm.core.feature.MultiVoiceForwardSettings.ID to 4L,
            com.nice.mm.core.feature.MultiVoiceMergeSettings.ID to 4L))
    }
}
