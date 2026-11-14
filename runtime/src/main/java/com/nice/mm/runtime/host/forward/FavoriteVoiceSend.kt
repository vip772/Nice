package com.nice.mm.runtime.host.forward

import android.os.SystemClock
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.core.lifecycle.DeferredCleanup
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.FutureTask
import java.util.concurrent.Future
import java.util.concurrent.RejectedExecutionException

/** Download waits release the worker; probes exist only while an explicit send is pending. */
internal class FavoriteVoiceSend(private val host: ForwardHost) : DeferredCleanup {
    private val context = host.context
    private val main = ForwardHandler(context)
    private val operations = ConcurrentHashMap.newKeySet<Operation>()
    @Volatile private var closed = false
    init { context.own(this) }

    fun enqueue(id: Long, target: String, complete: (Boolean) -> Unit): SelectedMessageSendHandle? =
        enqueueWithStatus(id, target, {}, complete)

    fun enqueueWithStatus(id: Long, target: String, downloading: () -> Unit,
        complete: (Boolean) -> Unit): SelectedMessageSendHandle? {
        if (target.isBlank()) return null
        return prepare(id, downloading, { source -> host.voices.send(target, source.path, source.durationMillis) }, complete)
    }

    /** The same bounded download operation owns preview decoding until its worker really exits. */
    fun prepare(id: Long, downloading: () -> Unit, consume: (ForwardFavorites.VoiceSource) -> Boolean,
        complete: (Boolean) -> Unit): SelectedMessageSendHandle? {
        if (closed || !context.isActive() || id <= 0) return null
        val permit = try { PENDING.reserve(context.id(), 1) } catch (_: RejectedExecutionException) { return null }
        val operation = Operation(id, consume, downloading, complete, permit, SystemClock.elapsedRealtime() + 60_000L)
        synchronized(this) {
            if (closed) { permit.close(); return null }
            operations.add(operation)
        }
        if (!schedule(operation, 0)) { finish(operation, false, notify = false); return null }
        return SelectedMessageSendHandle { cancel(operation) }
    }

    private fun schedule(operation: Operation, delay: Long): Boolean = synchronized(this) {
        if (operation.finished || operation.canceled || closed) false else main.postDelayed(operation.next, delay)
    }
    private fun active(operation: Operation) = !closed && context.isActive() && !operation.canceled &&
        !Thread.currentThread().isInterrupted && SystemClock.elapsedRealtime() < operation.deadline

    private fun probe(operation: Operation) {
        // Publish the interruptible task before submission: cancellation may race a fast worker.
        val task = synchronized(this) {
            if (operation.finished || operation.running || operation.task != null) return
            FutureTask<Unit> { runProbe(operation) }.also { operation.task = it }
        }
        if (!active(operation)) { task.cancel(false); finish(operation, false); return }
        try {
            val queued = context.submit { task.run() }
            val canceled = synchronized(this) {
                if (operation.task === task) operation.queued = queued
                operation.canceled || operation.finished
            }
            if (canceled) queued.cancel(true)
        } catch (failure: RejectedExecutionException) {
            task.cancel(false)
            context.report(failure)
            finish(operation, false)
        }
    }
    private fun runProbe(operation: Operation) {
        synchronized(this) {
            if (operation.finished || operation.canceled) return
            operation.running = true
        }
        var sent = false
        var waiting = false
        try {
            if (active(operation) && host.sameAccount()) {
                val source = host.mediaSender.favorites().voiceSource(operation.id, !operation.requested)
                val first = !operation.requested
                operation.requested = true
                if (source == null) {
                    waiting = active(operation)
                    if (first && waiting) operation.downloading()
                } else if (active(operation)) sent = operation.consume(source)
            }
        } catch (failure: Throwable) { if (active(operation)) context.report(failure) }
        finally {
            val retry = waiting && active(operation)
            synchronized(this) { operation.running = false; operation.task = null; operation.queued = null }
            if (!(retry && schedule(operation, 500L))) finish(operation, sent)
        }
    }
    private fun cancel(operation: Operation) {
        val tasks = synchronized(this) {
            operation.canceled = true
            operation.task to operation.queued
        }
        tasks.first?.cancel(true)
        tasks.second?.cancel(true)
        main.removeCallbacks(operation.next)
        finish(operation, false)
    }
    private fun finish(operation: Operation, sent: Boolean, notify: Boolean = true) {
        synchronized(this) {
            if (operation.finished || operation.running) return
            operation.finished = true
            operation.task = null
            operation.queued = null
            operations.remove(operation)
        }
        main.removeCallbacks(operation.next)
        try { operation.permit.close() } finally {
            if (notify) try { operation.complete(sent) } catch (failure: Throwable) { context.report(failure) }
        }
    }
    override fun close() {
        closed = true
        operations.toList().forEach(::cancel)
    }
    override fun cleanupComplete() = operations.isEmpty()
    private inner class Operation(val id: Long, val consume: (ForwardFavorites.VoiceSource) -> Boolean,
        val downloading: () -> Unit, val complete: (Boolean) -> Unit,
        val permit: AutoCloseable, val deadline: Long) {
        val next = Runnable { probe(this) }
        @Volatile var canceled = false
        var requested = false
        var running = false
        var finished = false
        var task: FutureTask<Unit>? = null
        var queued: Future<*>? = null
    }
    companion object { private val PENDING = ResourceBudget(16, 16, 1) }
}
