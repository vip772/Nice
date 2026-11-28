package com.nice.mm.runtime.host.inputhint

import android.content.ContentValues
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import com.nice.mm.core.feature.InputHintSettings as S
import com.nice.mm.runtime.host.chatrecord.ChatRecordStore
import com.nice.mm.runtime.host.forward.WeChatMessage
import java.util.Calendar
import java.util.LinkedHashMap

/** Source day/dedup/count rules. Compact contributions replace retained message bodies.
 * One worker, 256 coalesced IDs; overflow requests a full read, never drops a message count. */
internal class OutgoingStatistics(
    private val feature: FeatureContext,
    private val store: ChatRecordStore,
    private val publish: (String, InputHintStats) -> Unit,
) {
    private val lock = Any()
    private val pending = LinkedHashSet<Long>()
    private var full = false
    @Volatile private var running = false
    private var executing = 0
    @Volatile private var closed = false
    private var cachedDay = ""
    private val messages = LinkedHashMap<String, InputHintStats>()
    private var totals = InputHintStats()
    fun idle() = synchronized(lock) { executing == 0 }
    fun changed(call: FeatureInvocation) {
        val table = call.argument(0) as? String ?: return
        val lower = table.lowercase(java.util.Locale.US)
        if (lower != "message" && !lower.startsWith("message_") && !lower.endsWith("_message")) return
        val count = (call.result() as? Number)?.toLong() ?: return
        if (count <= 0L) return
        val methodArgs = call.argumentCount()
        val values = if (methodArgs == 4) call.argument(2) as? ContentValues else call.argument(1) as? ContentValues
        if (methodArgs == 4 && values?.getAsInteger("isSend") == 0) return
        var id = 0L
        for (key in listOf("msgId", "msgid", "_id", "rowid")) {
            val value = runCatching { values?.getAsLong(key) ?: 0L }.getOrDefault(0L)
            if (value > 0) { id = value; break }
        }
        if (id <= 0 && methodArgs == 4) id = count
        if (id <= 0 && methodArgs != 4) {
            val where = call.argument(if (methodArgs == 3) 1 else 2) as? String
            val args = call.argument(if (methodArgs == 3) 2 else 3) as? Array<*>
            if (where?.trim()?.matches(Regex("(?i)msgid\\s*=\\s*\\?")) == true && args?.size == 1)
                id = (args[0] as? String)?.toLongOrNull()?.takeIf { it > 0 } ?: 0L
        }
        // A multi-row mutation cannot be represented by a single values/where ID.
        request(if (methodArgs != 4 && count > 1) 0L else id)
    }
    fun request(id: Long = 0L) {
        synchronized(lock) {
            if (closed || !feature.isActive) return
            if (id <= 0 || pending.size >= 256) { full = true; pending.clear() }
            else if (!full) pending.add(id)
            if (running) return
            running = true
        }
        try { feature.submit { drain() } } catch (failure: RuntimeException) {
            synchronized(lock) { running = false }
            feature.report(failure)
        }
    }
    private fun drain() {
        synchronized(lock) { executing++ }
        var released = false
        try {
            while (!closed && feature.isActive) {
                val work = synchronized(lock) {
                    val next = full to pending.toList()
                    full = false; pending.clear(); next
                }
                try {
                    val today = InputHintModel.dayKey(System.currentTimeMillis())
                    if (work.first || cachedDay != today) reload(today)
                    else for (id in work.second) apply(id)
                    if (!closed && feature.isActive) publish(cachedDay, totals)
                } catch (failure: Exception) {
                    // A failed/partial reload never replaces the last published snapshot.
                    cachedDay = ""; messages.clear(); totals = InputHintStats(); feature.report(failure)
                }
                synchronized(lock) {
                    if (!full && pending.isEmpty()) { running = false; released = true; return }
                }
            }
        } finally {
            synchronized(lock) { executing--; if (!released) running = false; if (closed) { messages.clear(); totals = InputHintStats(); pending.clear(); full = false } }
        }
    }
    private fun reload(today: String) {
        messages.clear(); totals = InputHintStats(); cachedDay = ""
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val start = calendar.timeInMillis
        calendar.add(Calendar.DAY_OF_MONTH, 1)
        store.outgoing(start, calendar.timeInMillis) { message ->
            if (!closed && message.isOutgoing()) {
                val key = key(message)
                if (!messages.containsKey(key)) { check(messages.size < S.MAX_MESSAGES); replace(key, contribution(message)) }
            }
        }
        store.requireCurrent()
        check(InputHintModel.dayKey(System.currentTimeMillis()) == today)
        cachedDay = today
    }
    private fun apply(id: Long) {
        val row = store.message(id)
        val key = "id:$id"
        if (row == null) { replace(key, null); return }
        val millis = if (row.createTime < 100_000_000_000L) row.createTime * 1000 else row.createTime
        if (row.isOutgoing() && InputHintModel.dayKey(millis) == cachedDay) {
            check(messages.containsKey(key) || messages.size < S.MAX_MESSAGES)
            replace(key, contribution(row))
        } else replace(key, null)
    }
    private fun key(message: WeChatMessage) = if (message.msgId > 0) "id:${message.msgId}" else
        "row:${message.msgSvrId}:${message.createTime}:${message.talker}:${message.type}:${message.content.hashCode()}"
    private fun contribution(message: WeChatMessage): InputHintStats {
        val text = message.isText()
        return InputHintStats(1, if (text) 1 else 0, if (text) message.bodyContent().let { it.codePointCount(0, it.length).toLong() } else 0,
            if (message.isEmoji()) 1 else 0, if (message.isTransfer()) 1 else 0, if (message.isRedPacket()) 1 else 0, if (message.isFile()) 1 else 0)
    }
    /** Maintain totals once per changed ID; never allocate/fold the full day on each write. */
    private fun replace(key: String, next: InputHintStats?) {
        val previous = if (next == null) messages.remove(key) else messages.put(key, next)
        val old = previous ?: InputHintStats()
        val value = next ?: InputHintStats()
        totals = InputHintStats(totals.totalMessages - old.totalMessages + value.totalMessages,
            totals.textMessages - old.textMessages + value.textMessages,
            totals.textCharacters - old.textCharacters + value.textCharacters,
            totals.emojiMessages - old.emojiMessages + value.emojiMessages,
            totals.transferMessages - old.transferMessages + value.transferMessages,
            totals.redPacketMessages - old.redPacketMessages + value.redPacketMessages,
            totals.fileMessages - old.fileMessages + value.fileMessages)
    }
    fun close() {
        synchronized(lock) { closed = true; pending.clear(); full = false; if (executing == 0) { messages.clear(); totals = InputHintStats() } }
    }
}
