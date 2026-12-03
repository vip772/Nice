package com.nice.mm.runtime.host.grouprename

import android.os.Handler
import android.os.Looper
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.GroupRenameMonitorSettings as S
import com.nice.mm.core.lifecycle.KeyedCallbacks
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.core.lifecycle.SharedTasks
import java.util.ArrayDeque
import java.util.LinkedHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicLong

/** Source's serial notice lane with reservation before native capture and deferred close. */
internal class GroupRenameResources(private val feature: FeatureContext, initiallyPaused: Boolean = false) {
    private data class Work(val weight: Long, val action: () -> Unit)
    private val queue = ArrayDeque<Work>()
    private val handler = Handler(Looper.getMainLooper())
    private val sequence = AtomicLong()
    private val timers = KeyedCallbacks(object : KeyedCallbacks.Dispatcher {
        override fun enqueue(callback: Runnable, delayMillis: Long) = handler.postDelayed(callback, delayMillis)
        override fun remove(callback: Runnable) = handler.removeCallbacks(callback)
    }, TIMERS, S.ID, 256, ::active, feature::report)
    private val worker = run {
        // SharedTasks may retain its last closed empty owner until reopen; not the old generation.
        val errors = java.lang.ref.WeakReference(feature)
        WORKERS.open(S.ID, 1) { errors.get()?.report(it) }
    }
    private val delayed = LinkedHashMap<String, Long>()
    private var delayedBytes = 0L
    private var bytes = 0L
    private var capturing = 0
    private var submitted = false
    private var started = !initiallyPaused
    @Volatile private var closed = false
    private fun active() = !closed && feature.isActive

    fun start() {
        synchronized(queue) { if (!active()) return; started = true }
        schedule()
    }

    fun execute(weight: Long = 256L, action: () -> Unit): Boolean = capture(weight) { action }

    /** Reserve count and bytes before synchronous native capture; cleanup waits for its exit. */
    fun capture(weight: Long, capture: () -> (() -> Unit)): Boolean {
        synchronized(queue) {
            if (!active()) return false
            if (queue.size + capturing >= 256 || weight < 0 || weight > MAX_WORK_BYTES - bytes)
                throw RejectedExecutionException("Rename work capacity")
            bytes += weight
            capturing++
        }
        var queued = false
        try {
            val action = capture()
            synchronized(queue) {
                if (!active()) return false
                queue.addLast(Work(weight, action))
                queued = true
            }
        } finally {
            synchronized(queue) {
                capturing--
                if (!queued) bytes -= weight
            }
        }
        schedule()
        return true
    }

    fun delay(millis: Long, weight: Long, action: () -> Unit): Boolean {
        val key = sequence.incrementAndGet().toString()
        synchronized(queue) {
            if (!active()) return false
            if (weight < 0 || delayed.size >= 256 || delayedBytes > MAX_WORK_BYTES - weight)
                throw RejectedExecutionException("Rename delayed payload capacity")
            delayed[key] = weight
            delayedBytes += weight
        }
        try {
            val accepted = timers.post(key, millis) {
                try { if (active()) execute(weight, action) }
                finally { releaseDelay(key) }
            }
            if (!accepted) releaseDelay(key)
            return accepted
        } catch (failure: Throwable) {
            releaseDelay(key)
            throw failure
        }
    }

    private fun releaseDelay(key: String) = synchronized(queue) {
        delayed.remove(key)?.let { delayedBytes -= it }
    }

    private fun schedule() {
        synchronized(queue) {
            if (!active() || !started || submitted || queue.isEmpty()) return
            submitted = true
        }
        try {
            worker.submit({
                while (active()) {
                    val next = synchronized(queue) { queue.pollFirst() } ?: return@submit
                    try { if (active()) next.action() }
                    catch (failure: Throwable) { feature.report(failure) }
                    finally { synchronized(queue) { bytes -= next.weight } }
                }
            }, {
                synchronized(queue) { submitted = false }
                schedule()
            })
        } catch (failure: Throwable) {
            synchronized(queue) { submitted = false }
            throw failure
        }
    }

    fun close() {
        closed = true
        timers.close()
        synchronized(queue) {
            while (queue.isNotEmpty()) bytes -= queue.removeFirst().weight
            delayed.clear()
            delayedBytes = 0
        }
    }

    fun complete(): Boolean {
        if (!closed || synchronized(queue) {
                submitted || capturing != 0 || bytes != 0L || delayedBytes != 0L
            } || worker.size() != 0 || timers.outstandingCount() != 0) return false
        worker.close()
        return true
    }

    private companion object {
        const val MAX_WORK_BYTES = 4L * 1024 * 1024
        val WORKERS = SharedTasks(1, mapOf(S.ID to 1L))
        val TIMERS = ResourceBudget(256, 256, 1)
    }
}
