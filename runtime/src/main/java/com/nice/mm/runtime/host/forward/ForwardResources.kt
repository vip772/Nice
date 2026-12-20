package com.nice.mm.runtime.host.forward

import android.os.Handler
import android.os.Looper
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.KeyedCallbacks
import com.nice.mm.core.lifecycle.ResourceBudget
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicLong

internal fun FeatureInvocation.arguments(): Array<Any?> = Array(argumentCount()) { argument(it) }

/** Bounded per-generation callbacks; stale queued actions release their captures. */
internal class ForwardHandler(private val context: FeatureContext) : DeferredCleanup {
    private val handler = Handler(Looper.getMainLooper())
    private val keys = java.util.IdentityHashMap<Runnable, String>()
    private val sequence = AtomicLong()
    private val queue = KeyedCallbacks(object : KeyedCallbacks.Dispatcher {
        override fun enqueue(callback: Runnable, delayMillis: Long) = handler.postDelayed(callback, delayMillis)
        override fun remove(callback: Runnable) = handler.removeCallbacks(callback)
    }, CALLBACKS, context.id(), 32, context::isActive, context::report)
    init { context.own(this) }
    fun post(action: () -> Unit) = post(Runnable(action))
    fun post(action: Runnable) = postDelayed(action, 0)
    fun postDelayed(action: () -> Unit, delay: Long) = postDelayed(Runnable(action), delay)
    fun postDelayed(action: Runnable, delay: Long): Boolean {
        val key = synchronized(keys) { keys.getOrPut(action) { sequence.incrementAndGet().toString() } }
        val accepted = queue.post(key, delay) {
            synchronized(keys) { keys.remove(action) }
            action.run()
        }
        if (!accepted) synchronized(keys) { keys.remove(action) }
        return accepted
    }
    fun removeCallbacks(action: Runnable) { synchronized(keys) { keys.remove(action) }?.let(queue::cancel) }
    fun removeCallbacksAndMessages(@Suppress("UNUSED_PARAMETER") token: Any?) {
        val pending = synchronized(keys) { keys.values.toList().also { keys.clear() } }
        pending.forEach(queue::cancel)
    }
    override fun close() { queue.close(); synchronized(keys) { keys.clear() } }
    override fun cleanupComplete() = queue.outstandingCount() == 0
    companion object {
        private val CALLBACKS = ResourceBudget(mapOf("message_forward" to 128L,
            "sns_fake_like" to 32L, "sns_fake_comment" to 32L, "sns_fake_forward" to 32L,
            "multi_voice_forward" to 32L, "multi_voice_merge" to 32L,
            "voice_panel" to 1L, "voice_preview" to 1L, "voice_playback_takeover" to 1L))
    }
}

internal class ForwardExecutor(private val context: FeatureContext) {
    @Volatile private var closed = false
    fun execute(action: () -> Unit) {
        if (closed) throw RejectedExecutionException("Forward executor closed")
        context.submit { if (!closed && context.isActive()) action() }
    }
    fun clear() { closed = true }
    fun shutdown() { closed = true }
}

/** Failed releases stay registered; no component cleanup runs under the collection lock. */
internal class ForwardScope(private val context: FeatureContext) : AutoCloseable {
    private val resources = ArrayList<AutoCloseable>()
    fun register(action: () -> Unit) { synchronized(resources) { check(resources.size < 32); resources.add(AutoCloseable(action)) } }
    override fun close() {
        var failure: Throwable? = null
        for (resource in synchronized(resources) { resources.toList() }) {
            try { resource.close(); synchronized(resources) { resources.remove(resource) } }
            catch (error: Throwable) { context.report(error); failure = error }
        }
        failure?.let { throw it }
    }
}
