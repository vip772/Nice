package com.nice.mm.runtime.host.conversationanalysis

import com.nice.mm.core.feature.FeatureContext
import java.util.concurrent.Future
import java.util.concurrent.FutureTask
import java.util.concurrent.RejectedExecutionException

/** Bounded dialog-level tasks submitted only through the feature's TaskOwner. */
internal class AnalysisExecutor(private val feature: FeatureContext, private val capacity: Int) :
    AutoCloseable {
    private class Task(val work: FutureTask<Unit>, @Volatile var owner: Future<*>? = null)

    private val lock = Any()
    private val tasks = LinkedHashSet<Task>()
    @Volatile private var closed = false

    fun execute(block: () -> Unit): Future<*> {
        val record: Task
        synchronized(lock) {
            if (closed || !feature.isActive)
                throw RejectedExecutionException("Analysis owner closed")
            if (tasks.size >= capacity) throw RejectedExecutionException("Analysis task capacity")
            record =
                Task(
                    FutureTask {
                        if (!closed && feature.isActive) block()
                        Unit
                    }
                )
            tasks.add(record)
        }
        return try {
            val owner = feature.submit {
                try {
                    record.work.run()
                } finally {
                    synchronized(lock) { tasks.remove(record) }
                }
            }
            synchronized(lock) {
                record.owner = owner
                if (closed) {
                    record.work.cancel(true)
                    owner.cancel(true)
                }
            }
            owner
        } catch (failure: RuntimeException) {
            synchronized(lock) { tasks.remove(record) }
            record.work.cancel(true)
            throw failure
        }
    }

    override fun close() {
        val pending =
            synchronized(lock) {
                if (closed) return
                closed = true
                tasks.toList().also { tasks.clear() }
            }
        pending.forEach {
            it.work.cancel(true)
            it.owner?.cancel(true)
        }
    }
}
