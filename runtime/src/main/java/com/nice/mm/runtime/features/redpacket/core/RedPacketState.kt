package com.nice.mm.runtime.features.redpacket.core

import android.text.TextUtils
import java.util.Collections
import com.nice.mm.core.lifecycle.BoundedStateMap
import com.nice.mm.core.feature.FeatureContext

/**
 * 红包功能运行时状态。
 */
class RedPacketState(private val featureContext: FeatureContext) : AutoCloseable {
    private val retained = com.nice.mm.core.lifecycle.StateCapacity(8L * 1024 * 1024, GLOBAL_RETAINED)
    private val ownedTables = ArrayList<AutoCloseable>(20)
    private fun <K, V> table(): BoundedStateMap<K, V> {
        val table = BoundedStateMap<K, V>(512, retained, { key, value -> 96L + retainedWeight(key) + retainedWeight(value) }, this)
        ownedTables.add(table)
        return table
    }
    private fun retainedWeight(value: Any?): Long = when(value) {
        is String -> {
            if(value.length > 32768) throw java.util.concurrent.RejectedExecutionException("State string capacity unavailable")
            40L + value.length * 2L
        }
        is com.nice.mm.core.feature.PaymentRequestInfo -> value.retainedBytes().toLong()
        is RedPacketEffectiveRule -> value.retainedBytes()
        else -> 256L // Opaque request/identity reference only; host-owned object graphs are not measured.
    }
    private var closed = false

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        ownedTables.forEach { it.close() }
        ownedTables.clear()
        retained.replace(recentBytes, 0)
        recentBytes = 0
        recentContentQueue.clear()
        requestBytes = 0
        packetBytes = 0
    }

    @JvmField
    val processedRedBags: MutableSet<String> = Collections.newSetFromMap(table<String, Boolean>())

    @JvmField
    val processedRedBagIds: MutableSet<String> = Collections.newSetFromMap(table<String, Boolean>())

    @JvmField
    val recordedAmountKeys: MutableSet<String> = Collections.newSetFromMap(table<String, Boolean>())

    @JvmField
    val notifiedRedBags: MutableSet<String> = Collections.newSetFromMap(table<String, Boolean>())

    @JvmField
    val failedNotifiedRedBags: MutableSet<String> = Collections.newSetFromMap(table<String, Boolean>())

    @JvmField
    val senderMap: MutableMap<String, String> = table()

    @JvmField
    val contentMap: MutableMap<String, String> = table()

    @JvmField
    val talkerMap: MutableMap<String, String> = table()

    @JvmField
    val ruleMap: MutableMap<String, RedPacketEffectiveRule> = table()

    private var recentBytes = 0L
    private val recentContentQueue = java.util.ArrayDeque<String>()
    val recentContents: List<String>
        @Synchronized get() = recentContentQueue.toList()

    private val silentPackets: MutableMap<String, com.nice.mm.core.feature.PaymentRequestInfo> = table()
    @JvmField
    val silentRedPacketMap: Map<String, com.nice.mm.core.feature.PaymentRequestInfo> = Collections.unmodifiableMap(silentPackets)
    private var packetBytes = 0

    private class RequestIdentity(val request: Any) {
        override fun hashCode(): Int = System.identityHashCode(request)
        override fun equals(other: Any?): Boolean = other is RequestIdentity && other.request === request
    }
    private val silentReceiveRequestInfoMap: MutableMap<RequestIdentity, com.nice.mm.core.feature.PaymentRequestInfo> = table()
    private val silentOpenRequests: MutableMap<String, Any> = table()
    private var requestBytes = 0
    private val receiveRetryPending: MutableMap<String, Int> = table()

    class ReceiveRetry(val info: com.nice.mm.core.feature.PaymentRequestInfo, val attempt: Int)
    @Synchronized
    fun prepareReceiveRetry(sendId: String): ReceiveRetry? {
        if (closed || !featureContext.isActive() || !silentReceivingSet.contains(sendId) ||
            silentOpeningSet.contains(sendId) || receiveRetryPending.containsKey(sendId)) return null
        val info = silentPackets[sendId] ?: return null
        val next = (silentReceiveRetryMap[sendId] ?: 0) + 1
        if (next > 2) return null
        receiveRetryPending[sendId] = next
        clearReceiveRequests(sendId)
        return ReceiveRetry(info, next)
    }
    @Synchronized
    fun reserveOpenRetry(sendId: String, request: Any): Int {
        if (!matchesOpenRequest(sendId, request) || !silentOpeningSet.contains(sendId)) return 0
        val next = (silentOpenRetryMap[sendId] ?: 0) + 1
        if (next > 1) return 0
        silentOpenRetryMap[sendId] = next
        return next
    }

    @Synchronized
    fun attachReceiveRequest(request: Any, info: com.nice.mm.core.feature.PaymentRequestInfo): Boolean {
        if (closed || !featureContext.isActive() || !silentReceivingSet.contains(info.sendId()) || receiveRetryPending.containsKey(info.sendId())) return false
        if (silentReceiveRequestInfoMap.containsKey(RequestIdentity(request))) return false
        if (requestBytes + info.retainedBytes() > 2 * 1024 * 1024)
            throw java.util.concurrent.RejectedExecutionException("Payment request bytes unavailable")
        silentReceiveRequestInfoMap[RequestIdentity(request)] = info
        requestBytes += info.retainedBytes()
        return true
    }
    @Synchronized
    fun detachReceiveRequest(request: Any): com.nice.mm.core.feature.PaymentRequestInfo? {
        val info = silentReceiveRequestInfoMap.remove(RequestIdentity(request)) ?: return null
        requestBytes -= info.retainedBytes()
        return info
    }
    @Synchronized
    fun clearReceiveRequests(sendId: String) {
        silentReceiveRequestInfoMap.entries.forEach { (request, info) ->
            if (info.sendId() == sendId) detachReceiveRequest(request.request)
        }
    }
    @Synchronized
    fun beginSilentOpen(request: Any, sendId: String): com.nice.mm.core.feature.PaymentRequestInfo? {
        val info = silentReceiveRequestInfoMap[RequestIdentity(request)] ?: return null
        if (closed || !featureContext.isActive() || info.sendId() != sendId ||
            !silentReceivingSet.contains(sendId) || silentFinishedSet.contains(sendId)) return null
        if (!silentOpeningSet.add(sendId)) return null
        silentReceivingSet.remove(sendId)
        clearReceiveRequests(sendId)
        return info
    }
    @Synchronized
    fun attachOpenRequest(sendId: String, request: Any): Boolean {
        if (closed || !featureContext.isActive() || !silentOpeningSet.contains(sendId)) return false
        silentOpenRequests[sendId] = request
        return true
    }
    @Synchronized
    fun openRequest(sendId: String): Any? = silentOpenRequests[sendId]
    @Synchronized
    fun matchesOpenRequest(sendId: String, request: Any): Boolean =
        !closed && featureContext.isActive() && silentOpenRequests[sendId] === request
    @Synchronized
    fun finishSilent(sendId: String, request: Any): Boolean {
        if (!matchesOpenRequest(sendId, request) || !silentOpeningSet.contains(sendId)) return false
        if (!silentFinishedSet.add(sendId)) return false
        cleanupSilentPacket(sendId, true)
        return true
    }

    /** Only the currently attached open request can consume a terminal failure. */
    @Synchronized
    fun failSilentOpen(sendId: String, request: Any): com.nice.mm.core.feature.PaymentRequestInfo? {
        if (!matchesOpenRequest(sendId, request) || !silentOpeningSet.contains(sendId)) return null
        val info = silentPackets[sendId] ?: return null
        cleanupSilentPacket(sendId)
        return info
    }

    @JvmField
    val silentReceiveRetryMap: MutableMap<String, Int> = table()

    @JvmField
    val silentOpenRetryMap: MutableMap<String, Int> = table()

    @JvmField
    val silentReceivingSet: MutableSet<String> = Collections.newSetFromMap(table<String, Boolean>())

    @JvmField
    val silentOpeningSet: MutableSet<String> = Collections.newSetFromMap(table<String, Boolean>())

    @JvmField
    val silentFinishedSet: MutableSet<String> = Collections.newSetFromMap(table<String, Boolean>())

    init { featureContext.own(this) }

    @Synchronized
    fun markDetected(nativeUrl: String?, sender: String?, content: String?, talker: String?): Boolean {
        if (closed || !featureContext.isActive() || TextUtils.isEmpty(nativeUrl)) return false
        val key = nativeUrl ?: return false
        val safeContent = content ?: ""
        val oldContent = contentMap[key]
        val oldSender = senderMap[key]
        val oldTalker = talkerMap[key]
        val oldRecentBytes = recentBytes
        val nextRecentBytes = if (oldContent == null) recentBytes + retainedWeight(safeContent) -
            (if (recentContentQueue.size == MAX_RECENT_CONTENT) retainedWeight(recentContentQueue.peekLast()) else 0L)
            else recentBytes
        val reservedRecentBytes = maxOf(oldRecentBytes, nextRecentBytes)
        retained.replace(oldRecentBytes, reservedRecentBytes)
        try {
            if (oldContent == null || oldContent.isEmpty()) contentMap[key] = safeContent
            if (oldContent == null) {
                senderMap[key] = sender ?: ""
                talkerMap[key] = talker ?: ""
            } else {
                fillIfEmpty(senderMap, key, sender)
                fillIfEmpty(talkerMap, key, talker)
            }
        } catch (failure: RuntimeException) {
            // No partial detection is retained if any table rejects admission.
            // Detection only fills missing/empty fields; reverse rollback needs no new capacity.
            restore(talkerMap, key, oldTalker)
            restore(senderMap, key, oldSender)
            restore(contentMap, key, oldContent)
            retained.replace(reservedRecentBytes, oldRecentBytes)
            throw failure
        }
        retained.replace(reservedRecentBytes, nextRecentBytes)
        if (oldContent != null) return false
        recentBytes = nextRecentBytes
        recentContentQueue.addFirst(safeContent)
        while (recentContentQueue.size > MAX_RECENT_CONTENT) recentContentQueue.removeLast()
        return true
    }

    @Synchronized
    fun markProcessed(nativeUrl: String?): Boolean {
        if (TextUtils.isEmpty(nativeUrl)) return false
        val key = nativeUrl ?: return false
        val id = redPacketId(key)
        if (closed || !featureContext.isActive()) return false
        if (processedRedBags.contains(key) || (id.isNotEmpty() && processedRedBagIds.contains(id))) return false
        val addedId = id.isNotEmpty() && processedRedBagIds.add(id)
        try {
            if (processedRedBags.add(key)) return true
        } catch (failure: RuntimeException) {
            if (addedId) processedRedBagIds.remove(id)
            throw failure
        }
        if (addedId) processedRedBagIds.remove(id)
        return false
    }

    @Synchronized
    fun hasProcessed(nativeUrl: String?): Boolean {
        if (TextUtils.isEmpty(nativeUrl)) return false
        val key = nativeUrl ?: return false
        if (processedRedBags.contains(key)) return true
        val id = redPacketId(key)
        return !TextUtils.isEmpty(id) && processedRedBagIds.contains(id)
    }

    @Synchronized
    fun markAmountRecorded(nativeUrl: String?): Boolean {
        if (closed || !featureContext.isActive()) return false
        val key = amountKey(nativeUrl)
        return !TextUtils.isEmpty(key) && recordedAmountKeys.add(key)
    }

    fun hasAmountRecorded(nativeUrl: String?): Boolean {
        val key = amountKey(nativeUrl)
        return !TextUtils.isEmpty(key) && recordedAmountKeys.contains(key)
    }

    @Synchronized
    fun markNotified(key: String?): Boolean {
        if (closed || !featureContext.isActive()) return false
        return !TextUtils.isEmpty(key) && notifiedRedBags.add(key ?: "")
    }

    @Synchronized
    fun markFailedNotified(key: String?): Boolean {
        if (closed || !featureContext.isActive()) return false
        return !TextUtils.isEmpty(key) && failedNotifiedRedBags.add(key ?: "")
    }

    /** Admit all receive state before sending any host request. */
    @Synchronized
    fun beginSilentReceive(sendId: String, info: com.nice.mm.core.feature.PaymentRequestInfo, attempt: Int): Boolean {
        if (closed || !featureContext.isActive() || sendId.isEmpty() || info.sendId() != sendId || attempt !in 0..2) return false
        if (silentFinishedSet.contains(sendId) || silentOpeningSet.contains(sendId)) return false
        val expectedRetry = receiveRetryPending[sendId]
        if (attempt == 0) {
            if (silentReceivingSet.contains(sendId) || expectedRetry != null) return false
        } else if (expectedRetry != attempt) return false
        val previousInfo = silentRedPacketMap[sendId]
        val nextBytes = packetBytes - (previousInfo?.retainedBytes() ?: 0) + info.retainedBytes()
        if (nextBytes > 2 * 1024 * 1024) throw java.util.concurrent.RejectedExecutionException("Payment packet bytes unavailable")
        val previousAttempt = silentReceiveRetryMap[sendId]
        val wasReceiving = silentReceivingSet.contains(sendId)
        try {
            silentPackets[sendId] = info
            silentReceiveRetryMap[sendId] = attempt
            silentReceivingSet.add(sendId)
        } catch (failure: RuntimeException) {
            if (previousInfo == null) silentPackets.remove(sendId)
            else silentPackets[sendId] = previousInfo
            if (previousAttempt == null) silentReceiveRetryMap.remove(sendId)
            else silentReceiveRetryMap[sendId] = previousAttempt
            if (!wasReceiving) silentReceivingSet.remove(sendId)
            throw failure
        }
        packetBytes = nextBytes
        receiveRetryPending.remove(sendId)
        return true
    }

    /** Release only this generation's silent workflow, leaving unrelated UI/detection state intact. */
    @Synchronized
    fun clearSilentRequests() {
        silentPackets.keys.toList().forEach { cleanupSilentPacket(it, true) }
    }

    @JvmOverloads
    @Synchronized
    fun cleanupSilentPacket(sendId: String?, preserveDetection: Boolean = false) {
        if (TextUtils.isEmpty(sendId)) return
        val key = sendId ?: return
        val info = silentRedPacketMap[key]
        if (info != null && !preserveDetection) {
            val nativeUrl = info["nativeurl"] as? String
            if (!TextUtils.isEmpty(nativeUrl)) {
                senderMap.remove(nativeUrl)
                contentMap.remove(nativeUrl)
                talkerMap.remove(nativeUrl)
                ruleMap.remove(nativeUrl)
            }
        }
        silentReceivingSet.remove(key)
        silentOpeningSet.remove(key)
        silentReceiveRetryMap.remove(key)
        silentOpenRetryMap.remove(key)
        val removed = silentPackets.remove(key)
        if (removed != null) packetBytes -= removed.retainedBytes()
        clearReceiveRequests(key)
        silentOpenRequests.remove(key)
        receiveRetryPending.remove(key)
    }

    private fun restore(map: MutableMap<String, String>, key: String, previous: String?) {
        if (previous == null) map.remove(key) else map[key] = previous
    }

    private fun fillIfEmpty(map: MutableMap<String, String>, key: String, value: String?) {
        if (TextUtils.isEmpty(value)) return
        val old = map[key]
        if (TextUtils.isEmpty(old)) map[key] = value ?: return
    }

    private fun amountKey(nativeUrl: String?): String {
        val id = redPacketId(nativeUrl)
        return if (!TextUtils.isEmpty(id)) "sendid:$id" else nativeUrl ?: ""
    }

    companion object {
        private val GLOBAL_RETAINED = com.nice.mm.core.lifecycle.StateCapacity(16L * 1024 * 1024)
        private const val MAX_RECENT_CONTENT = 30

        @JvmStatic
        fun redPacketId(nativeUrl: String?): String {
            if (TextUtils.isEmpty(nativeUrl)) return ""
            var sendId = nativeUrlParam(nativeUrl, "sendid")
            if (TextUtils.isEmpty(sendId)) sendId = nativeUrlParam(nativeUrl, "sendId")
            return sendId
        }

        private fun nativeUrlParam(url: String?, key: String?): String {
            if (TextUtils.isEmpty(url) || TextUtils.isEmpty(key)) return ""
            try {
                val actualUrl = url ?: return ""
                val prefix = "$key="
                var start = actualUrl.indexOf('?')
                start = if (start >= 0) start + 1 else 0
                while (start < actualUrl.length) {
                    var end = actualUrl.indexOf('&', start)
                    if (end < 0) end = actualUrl.length
                    if (actualUrl.startsWith(prefix, start)) {
                        return actualUrl.substring(start + prefix.length, end)
                    }
                    start = end + 1
                }
            } catch (_: Throwable) {
            }
            return ""
        }
    }
}
