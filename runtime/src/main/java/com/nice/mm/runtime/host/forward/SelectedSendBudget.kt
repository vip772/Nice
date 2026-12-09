package com.nice.mm.runtime.host.forward

/** Budgets retained work across preparation, Handler admission, queued and active batches. */
internal class SelectedSendBudget {
    private var closed = false

    fun acquire(snapshots: List<SelectedMessageSnapshot>, targetCount: Int): Lease? {
        if (snapshots.size > MAX_ITEMS) return null
        val bytes = if (snapshots.size > 1) snapshots.sumOf(SelectedMessageSnapshot::retainedWeight) else 0L
        return acquire(snapshots.size, targetCount, bytes)
    }

    fun acquire(itemCount: Int, targetCount: Int): Lease? = acquire(itemCount, targetCount, 0L)

    private fun acquire(itemCount: Int, targetCount: Int, multiBytes: Long): Lease? { synchronized(LOCK) {
        if (closed || itemCount <= 0 || targetCount <= 0) return null
        val work = itemCount.toLong() * targetCount.toLong()
        if (batches >= MAX_BATCHES || itemCount > MAX_ITEMS - items ||
            targetCount > MAX_TARGETS - targets || work > MAX_DELIVERIES - deliveries ||
            multiBytes > MAX_MULTI_SNAPSHOT_BYTES - retainedMultiBytes) return null
        batches++
        items += itemCount
        targets += targetCount
        deliveries += work
        retainedMultiBytes += multiBytes
        return Lease(itemCount, targetCount, work, multiBytes)
    } }

    fun close() { synchronized(LOCK) { closed = true } }

    internal inner class Lease(
        private val itemCount: Int, private val targetCount: Int, private val work: Long,
        private val multiBytes: Long
    ) {
        private val released = java.util.concurrent.atomic.AtomicBoolean()
        fun release(): Boolean {
            if (!released.compareAndSet(false, true)) return false
            synchronized(LOCK) {
                batches--
                items -= itemCount
                targets -= targetCount
                deliveries -= work
                retainedMultiBytes -= multiBytes
            }
            return true
        }
    }

    companion object {
        private val LOCK = Any()
        private var batches = 0
        private var items = 0
        private var targets = 0
        private var deliveries = 0L
        private var retainedMultiBytes = 0L
        const val MAX_MULTI_SNAPSHOT_BYTES = 4L * 1024 * 1024
        private const val MAX_BATCHES = 16
        private const val MAX_ITEMS = 256
        private const val MAX_TARGETS = 4096
        private const val MAX_DELIVERIES = 65_536L
    }
}
