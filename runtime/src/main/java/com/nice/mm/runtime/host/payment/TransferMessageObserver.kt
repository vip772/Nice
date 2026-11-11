package com.nice.mm.runtime.host.payment

import com.nice.mm.core.feature.FeatureContext
import java.util.ArrayDeque

/** Detached immutable message snapshot. No host receiver survives the synchronous observation. */
data class TransferObservedMessage(
    val talker: String,
    val sender: String,
    val content: String,
    val group: Boolean,
    val outgoing: Boolean,
    val createTime: Long
)

/** The same 3180 AddMsg entries as redpacket, routed through the reviewed shared adapter. */
class TransferMessageObserver(
    private val feature: FeatureContext,
    version: Long,
    loader: ClassLoader,
    private val directory: PaymentDirectory,
    private val consume: (TransferObservedMessage) -> Unit
) : AutoCloseable {
    private val payloads = PaymentMessagePayload(version, loader)
    private val pending = ArrayDeque<TransferObservedMessage>()
    private var characters = 0L
    private var draining = false
    private var closed = false
    init {
        feature.own(this)
        for (method in payloads.entryPoints()) feature.modify(method) { call ->
            if (feature.isActive()) {
                try { capture(call.argument(0)) }
                catch (failure: Exception) { feature.report(failure) }
            }
            call.proceed()
        }
    }
    private fun capture(argument: Any?) {
        val payload = payloads.unwrap(argument) ?: return
        val content = payloads.content(payload).orEmpty()
        if (!content.contains("<wcpayinfo", true) ||
            !(content.contains("<transfer", true) || content.contains("<transcation", true) || content.contains("<transaction", true) || content.contains("<trans_id", true))) return
        if (content.length > 262144) throw IllegalArgumentException("Transfer message capacity")
        val from = payloads.from(payload).orEmpty()
        val to = payloads.to(payload).orEmpty()
        if (from.length > 512 || to.length > 512) throw IllegalArgumentException("Transfer identity capacity")
        val self = directory.account()
        val outgoing = self.isNotEmpty() && from == self
        if (outgoing) return
        val talker = when {
            to.endsWith("@chatroom") -> to
            from.endsWith("@chatroom") -> from
            outgoing && to.isNotBlank() -> to
            else -> from.ifBlank { to }
        }
        val prefix = content.indexOf(":\n")
        val sender = if (prefix in 1..512 && content.indexOf('<') > prefix) content.substring(0, prefix) else from
        val snapshot = TransferObservedMessage(talker, sender, content,
            talker.endsWith("@chatroom"), outgoing, payloads.createTime(payload))
        synchronized(this) {
            if (closed || !feature.isActive()) return
            if (pending.size >= 64 || characters + content.length > 524288) throw IllegalStateException("Transfer inbox capacity")
            pending.addLast(snapshot)
            characters += content.length
            if (draining) return
            draining = true
        }
        try { feature.submit(::drain) }
        catch (failure: RuntimeException) {
            synchronized(this) { draining = false; pending.clear(); characters = 0 }
            throw failure
        }
    }
    private fun drain() {
        while (feature.isActive()) {
            val message = synchronized(this) {
                if (closed || pending.isEmpty()) { draining = false; return }
                pending.removeFirst().also { characters -= it.content.length }
            }
            try { directory.verifyAccount(); if (feature.isActive()) consume(message) }
            catch (failure: Exception) { feature.report(failure) }
        }
        synchronized(this) { draining = false; pending.clear(); characters = 0 }
    }
    override fun close() {
        synchronized(this) { closed = true; pending.clear(); characters = 0 }
    }
}