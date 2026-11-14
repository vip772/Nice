package com.nice.mm.runtime.host.forward
internal data class ForwardEmojiPayload(val md5: String, val size: Int, val type: Int, val content: String)
internal class ForwardVoicePayload(val fileName: String, val durationMillis: Int,
    private val rollback: ForwardDisk.Rollback? = null) : AutoCloseable {
    private val transferred = java.util.concurrent.atomic.AtomicBoolean()
    fun commit() { if (transferred.compareAndSet(false, true)) rollback?.commit() }
    override fun close() { if (!transferred.get()) rollback?.close() }
}
