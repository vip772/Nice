package com.nice.mm.runtime.host.forward

/** A stop notification cannot release payloads until a worker has actually left its send. */
internal class ForwardBatchCompletion(private val complete: (Int, Int, Boolean) -> Unit) {
    private data class Result(val success: Int, val total: Int, val canceled: Boolean)
    private var running = false
    private var finished = false
    private var pending: Result? = null

    @Synchronized fun enter(): Boolean {
        if (finished || pending != null || running) return false
        running = true
        return true
    }
    fun leave() {
        val result = synchronized(this) {
            check(running)
            running = false
            pending?.takeIf { !finished }?.also { finished = true }
        }
        result?.let { complete(it.success, it.total, it.canceled) }
    }
    fun finish(success: Int, total: Int, canceled: Boolean) {
        val result = synchronized(this) {
            if (finished || pending != null) return
            val value = Result(success, total, canceled)
            pending = value
            if (running) null else value.also { finished = true }
        }
        result?.let { complete(it.success, it.total, it.canceled) }
    }
}