package com.nice.mm.runtime.host.groupbar

import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.SharedTasks

/**
 * One serial writer, coalesced by setting key; never competes with downloads or reorders updates.
 */
internal class GroupBarPersistence(private val owner: GroupBarServices) : DeferredCleanup {
    private val tasks = WRITERS.open(owner.feature.id(), 2, owner.feature::report)
    private val lock = Any()
    private val pending = linkedMapOf<String, Any>()
    private var scheduled = false
    private var closed = false
    private var retries = 0
    private val retry = Runnable { schedule() }

    init {
        owner.feature.own(this)
    }

    fun persist(changes: Map<String, Any>) {
        synchronized(lock) {
            if (closed || !owner.isActive()) return
            pending.putAll(changes)
            check(pending.size <= 64)
            retries = 0
        }
        owner.main.removeCallbacks(retry)
        schedule()
    }

    private fun schedule() {
        synchronized(lock) {
            if (closed || scheduled || pending.isEmpty() || !owner.isActive()) return
            scheduled = true
        }
        try {
            tasks.submit { drain() }
        } catch (failure: java.util.concurrent.RejectedExecutionException) {
            failed(emptyMap(), failure)
        }
    }

    private fun drain() {
        while (true) {
            val batch =
                synchronized(lock) {
                    if (closed || !owner.isActive() || pending.isEmpty()) {
                        scheduled = false
                        return
                    }
                    pending.toMap().also { pending.clear() }
                }
            try {
                owner.writeChanges(batch)
            } catch (failure: Exception) {
                failed(batch, failure)
                return
            }
        }
    }

    private fun failed(batch: Map<String, Any>, failure: Exception) {
        val attempt =
            synchronized(lock) {
                val newer = pending.toMap()
                pending.clear()
                pending.putAll(batch)
                pending.putAll(newer)
                scheduled = false
                if (closed || !owner.isActive()) {
                    pending.clear()
                    0
                } else ++retries
            }
        owner.feature.report(failure)
        if (attempt in 1..2) owner.main.postDelayed(retry, attempt * 1000L)
    }

    override fun close() {
        synchronized(lock) {
            closed = true
            pending.clear()
        }
        owner.main.removeCallbacks(retry)
        tasks.close()
    }

    override fun cleanupComplete() = tasks.size() == 0

    companion object {
        private val WRITERS = SharedTasks(1, 2, 1)
    }
}
