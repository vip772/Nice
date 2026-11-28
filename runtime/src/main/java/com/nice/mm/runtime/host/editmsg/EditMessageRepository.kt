package com.nice.mm.runtime.host.editmsg

import android.content.ContentValues
import com.nice.mm.runtime.host.chatrecord.ChatRecordStore
import com.nice.mm.runtime.host.forward.WeChatMessage
import java.math.BigDecimal
import java.math.RoundingMode

data class EditableChatMessage(
    val msgId: Long,
    val talker: String,
    val isQuote: Boolean,
    val isTransfer: Boolean,
    val displayText: String,
    val replyText: String,
    val quotedText: String,
    val hasBackup: Boolean,
    val snapshot: WeChatMessage
)

data class EditMessageUpdate(
    val success: Boolean,
    val requiresReload: Boolean = false,
    val msgId: Long = 0L,
    val isTransfer: Boolean = false,
    val oldContent: String = "",
    val newContent: String = "",
    val oldDisplayText: String = "",
    val newDisplayText: String = "",
    val conflict: Boolean = false
)

internal class EditMessageRepository(
    private val store: ChatRecordStore,
    private val backups: MessageOriginals,
    private val writer: EditMessageWriter
) {
    @JvmOverloads
    fun editableMessage(msgId: Long, talker: String? = null): EditableChatMessage? =
        backups.withEditLock { editableMessageLocked(msgId, talker) }

    private fun editableMessageLocked(msgId: Long, talker: String?): EditableChatMessage? {
        val message = (if (talker == null) store.message(msgId) else store.message(msgId, talker)) ?: return null
        if (!isEditableMessage(message)) return null
        val body = bodyContentFor(message, message.content)
        val quote = isQuote(message)
        val transfer = isTransfer(message)
        return EditableChatMessage(
            msgId = message.msgId,
            talker = message.talker,
            isQuote = quote,
            isTransfer = transfer,
            displayText = when {
                transfer -> transferDisplayText(body)
                quote -> quoteDisplayText(body)
                else -> body
            },
            replyText = when {
                transfer -> transferAmountYuan(body)
                quote -> xmlTag(body, "title")
                else -> body
            },
            quotedText = if (quote) quoteReferText(body) else "",
            hasBackup = backups.contains(message.msgId),
            snapshot = message
        )
    }

    fun save(msgId: Long, newReplyText: String, newQuotedText: String): Boolean {
        return saveWithResult(msgId, newReplyText, newQuotedText).success
    }

    @JvmOverloads
    fun saveWithResult(
        msgId: Long,
        newReplyText: String,
        newQuotedText: String,
        expected: WeChatMessage? = null
    ): EditMessageUpdate = backups.withEditLock {
        saveWithResultLocked(msgId, newReplyText, newQuotedText, expected)
    }

    private fun saveWithResultLocked(
        msgId: Long,
        newReplyText: String,
        newQuotedText: String,
        expected: WeChatMessage?
    ): EditMessageUpdate {
        val message = (if (expected == null) store.message(msgId) else store.message(msgId, expected.talker))
            ?: return EditMessageUpdate(false)
        if (expected != null && !sameMessage(message, expected)) return EditMessageUpdate(false, conflict = true)
        if (!isEditableMessage(message)) return EditMessageUpdate(false)
        val oldContent = message.content
        val newBody = when {
            isTransfer(message) -> updateTransferBody(bodyContentFor(message, message.content), newReplyText) ?: return EditMessageUpdate(false)
            isQuote(message) -> updateQuoteBody(bodyContentFor(message, message.content), newReplyText, newQuotedText)
            else -> newReplyText
        }
        val newContent = withOriginalPrefix(message, newBody)
        require(newContent.length <= ChatRecordStore.MAX_CONTENT)
        val write = writeWithBackup(message, newContent)
        if (write.success && isQuote(message) && newQuotedText.isNotBlank()) {
            bestEffort { cascadeUpdateOriginalQuote(message, newQuotedText) }
        }
        if (write.success) {
            bestEffort { syncConversationPreview(message, newContent) }
        }
        return EditMessageUpdate(
            success = write.success,
            requiresReload = write.success && !write.notified,
            msgId = message.msgId,
            isTransfer = isTransfer(message),
            oldContent = oldContent,
            newContent = newContent,
            oldDisplayText = displayTextForContent(message, oldContent),
            newDisplayText = displayTextForContent(message, newContent)
        )
    }

    fun restore(msgId: Long): Boolean {
        return restoreWithResult(msgId).success
    }

    @JvmOverloads
    fun restoreWithResult(
        msgId: Long,
        expected: WeChatMessage? = null
    ): EditMessageUpdate = backups.withEditLock { restoreWithResultLocked(msgId, expected) }

    private fun restoreWithResultLocked(msgId: Long, expected: WeChatMessage?): EditMessageUpdate {
        val original = backups.read(msgId) ?: return EditMessageUpdate(false)
        val message = (if (expected == null) store.message(msgId) else store.message(msgId, expected.talker))
            ?: return EditMessageUpdate(false)
        if (expected != null && !sameMessage(message, expected)) return EditMessageUpdate(false, conflict = true)
        if (!isEditableMessage(message)) return EditMessageUpdate(false)
        val oldContent = message.content
        val write = updateMessageContent(message, original)
        if (write.success) {
            bestEffort { syncConversationPreview(message, original) }
            bestEffort { backups.remove(msgId) }
        }
        return EditMessageUpdate(
            success = write.success,
            requiresReload = write.success && !write.notified,
            msgId = message.msgId,
            isTransfer = isTransfer(message),
            oldContent = oldContent,
            newContent = original,
            oldDisplayText = displayTextForContent(message, oldContent),
            newDisplayText = displayTextForContent(message, original)
        )
    }

    // Auxiliary updates must not report an already persisted main edit as a failed write.
    private inline fun bestEffort(action: () -> Unit) {
        try { action() } catch (failure: Exception) { store.report(failure) }
    }
    private fun sameMessage(current: WeChatMessage, expected: WeChatMessage): Boolean =
        current.msgId == expected.msgId && current.msgSvrId == expected.msgSvrId &&
            current.talker == expected.talker && current.type == expected.type &&
            current.isSend == expected.isSend && current.createTime == expected.createTime &&
            current.content == expected.content

    private fun isQuote(message: WeChatMessage) = message.isApp() && message.isQuote()

    private fun isTransfer(message: WeChatMessage) = message.isApp() && message.isTransfer()

    private fun isEditableMessage(message: WeChatMessage): Boolean {
        return message.isText() || isQuote(message) || isTransfer(message)
    }

    private fun writeWithBackup(message: WeChatMessage, content: String): EditMessageWriter.Result {
        val created = backups.saveOriginal(message.msgId, message.content)
        val result = writer.write(message, content)
        if (!result.success && result.safeToRemoveBackup && created)
            bestEffort { backups.removeIfMatches(message.msgId, message.content) }
        return result
    }

    private fun updateMessageContent(message: WeChatMessage, content: String): EditMessageWriter.Result =
        writer.write(message, content)

    private fun syncConversationPreview(message: WeChatMessage, content: String) {
        val database = store
        val latest = store.latest(message.talker)
        if (latest?.msgId != message.msgId) return
        val values = ContentValues().apply {
            put("content", content)
            put("msgType", message.type.toString())
            put("isSend", message.isSend)
            put("digest", displayTextForContent(message, content))
        }
        val table = store.messageTableForTalker(message.talker)
        database.update("rconversation", values,
            "username=? AND ?=(SELECT msgId FROM \"$table\" WHERE talker=? ORDER BY createTime DESC,msgId DESC LIMIT 1) " +
                "AND (content=? OR content=?)",
            arrayOf(message.talker, message.msgId.toString(), message.talker, message.content, content))
    }

    private fun cascadeUpdateOriginalQuote(quoteMessage: WeChatMessage, newQuotedText: String) {
        val svrid = getQuoteSvrId(bodyContentFor(quoteMessage, quoteMessage.content))
        if (svrid <= 0L || svrid == quoteMessage.msgSvrId) return
        val original = store.byServerId(quoteMessage.talker, svrid) ?: return
        // A quote is display text, not a replacement XML payload for a transfer card.
        if (original.talker != quoteMessage.talker || (!original.isText() && !isQuote(original))) return
        val originalBody = bodyContentFor(original, original.content)
        val newBody = if (isQuote(original)) replaceFirstTag(originalBody, "title", newQuotedText) else newQuotedText
        val newContent = withOriginalPrefix(original, newBody)
        require(newContent.length <= ChatRecordStore.MAX_CONTENT)
        if (writeWithBackup(original, newContent).success) syncConversationPreview(original, newContent)
    }

    private fun withOriginalPrefix(message: WeChatMessage, body: String): String {
        val prefixEnd = message.content.indexOf(":\n")
        return if (message.isGroupChat() && message.isIncoming() && prefixEnd > 0) {
            message.content.substring(0, prefixEnd + 2) + body
        } else {
            body
        }
    }

    private fun displayTextForContent(message: WeChatMessage, content: String): String {
        val body = bodyContentFor(message, content)
        return when {
            isTransfer(message) -> transferDisplayText(body)
            isQuote(message) -> quoteDisplayText(body)
            else -> body
        }
    }

    private fun bodyContentFor(message: WeChatMessage, content: String): String {
        val prefixEnd = content.indexOf(":\n")
        return if (message.isGroupChat() && message.isIncoming() && prefixEnd > 0) {
            content.substring(prefixEnd + 2)
        } else {
            content
        }
    }

    private fun updateQuoteBody(body: String, replyText: String, quotedText: String): String {
        var updated = replaceFirstTag(body, "title", replyText)
        val refer = xmlSection(updated, "refermsg")
        if (refer.isNotBlank() && quotedText.isNotBlank()) {
            var referUpdated = updateReferContent(refer, quotedText)
            referUpdated = replaceFirstTag(referUpdated, "title", quotedText)
            if (referUpdated != refer) {
                require(updated.length - refer.length + referUpdated.length <= ChatRecordStore.MAX_CONTENT)
                updated = updated.replaceFirst(refer, referUpdated)
            }
        }
        return updated
    }

    private fun quoteDisplayText(body: String): String {
        val reply = xmlTag(body, "title")
        val quoted = quoteReferText(body)
        return if (quoted.isBlank()) reply else "$reply\n\n引用：$quoted"
    }

    private fun quoteReferText(body: String): String {
        val refer = xmlSection(body, "refermsg")
        val refContent = xmlTag(refer, "content")
        val refType = xmlTag(refer, "type")
        if (refType == "49" || refType == "57") {
            val nestedTitle = xmlTag(refContent, "title")
            if (nestedTitle.isNotBlank()) return nestedTitle
        }
        return firstNotBlank(
            refContent,
            xmlTag(refer, "title"),
            xmlTag(body, "refermsg")
        )
    }

    private fun getQuoteSvrId(body: String): Long {
        return firstNotBlank(
            xmlTag(xmlSection(body, "refermsg"), "svrid"),
            xmlTag(body, "svrid")
        ).toLongOrNull() ?: 0L
    }

    private fun transferDisplayText(body: String): String {
        val amount = transferAmountYuan(body)
        val desc = firstNotBlank(xmlTag(body, "feedesc"), xmlTag(body, "title"), xmlTag(body, "desc"))
        return if (amount.isBlank()) desc else "￥$amount"
    }

    private fun transferAmountYuan(body: String): String {
        transferDisplayAmountYuan(body)?.let { return it }
        val fen = firstNotBlank(xmlTag(body, "total_fee"), xmlTag(body, "feederval"), xmlTag(body, "fee"))
            .toLongOrNull()
            ?: amountTextToFen(firstNotBlank(xmlTag(body, "feedesc"), xmlTag(body, "title"), xmlTag(body, "desc")))
            ?: return ""
        return formatYuan(fen)
    }

    private fun updateTransferBody(body: String, amountText: String): String? {
        val yuan = amountInputToDisplayYuan(amountText) ?: return null
        val fen = amountInputToFen(yuan) ?: return null
        val amountDisplay = "￥$yuan"
        val hasAmountField = listOf("total_fee", "feederval", "fee", "feedesc").any { xmlSection(body, it).isNotBlank() } ||
            listOf("title", "desc", "payerdes", "receiverdes").any { looksLikeAmountText(xmlTag(body, it)) }
        if (!hasAmountField) return null
        var updated = body
        var changed = false
        for (tag in listOf("total_fee", "feederval", "fee")) {
            val next = replaceTagIfPresent(updated, tag, fen.toString())
            if (next != updated) {
                changed = true
                updated = next
            }
        }
        val feedescUpdated = replaceTagIfPresent(updated, "feedesc", amountDisplay)
        if (feedescUpdated != updated) {
            changed = true
            updated = feedescUpdated
        }
        for (tag in listOf("title", "desc", "payerdes", "receiverdes")) {
            val old = xmlTag(updated, tag)
            if (old.isBlank() || !looksLikeAmountText(old)) continue
            val next = replaceTagIfPresent(updated, tag, amountDisplay)
            if (next != updated) {
                changed = true
                updated = next
            }
        }
        return if (changed) updated else body
    }

    private fun transferDisplayAmountYuan(body: String): String? {
        for (tag in listOf("feedesc", "title", "desc", "payerdes", "receiverdes")) {
            amountTextToDisplayYuan(xmlTag(body, tag))?.let { return it }
        }
        return null
    }

    private fun replaceTagIfPresent(source: String, tag: String, value: String): String =
        replaceFirstTag(source, tag, value)

    private fun updateReferContent(refer: String, newText: String): String {
        val payload = xmlTag(refer, "content")
        if (payload.isBlank()) return refer
        val nested = xmlSection(payload, "title").isNotBlank() &&
            xmlTag(refer, "type") in listOf("49", "57")
        val nextPayload = if (nested) replaceFirstTag(payload, "title", newText) else newText
        // Normalize the outer payload to escaped text; do not turn CDATA text into child elements.
        return replaceFirstTag(refer, "content", nextPayload)
    }

    private fun amountInputToFen(value: String): Long? {
        val normalized = normalizedAmountInput(value) ?: return null
        if (normalized.isBlank()) return null
        return runCatching {
            val amount = BigDecimal(normalized)
            if (amount < BigDecimal.ZERO) return null
            amount
                .movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
        }.getOrNull()?.takeIf { it >= 0L }
    }

    private fun amountTextToFen(value: String): Long? {
        val numeric = amountTextToDisplayYuan(value) ?: return null
        return amountInputToFen(numeric)
    }

    private fun amountInputToDisplayYuan(value: String): String? {
        val normalized = normalizedAmountInput(value) ?: return null
        val scale = normalized.substringAfter('.', "").length.takeIf { normalized.contains('.') } ?: 0
        return runCatching {
            val amount = BigDecimal(normalized)
            if (amount < BigDecimal.ZERO) return null
            amount.setScale(scale, RoundingMode.UNNECESSARY).toPlainString()
        }.getOrNull()
    }

    private fun amountTextToDisplayYuan(value: String): String? = amountInputToDisplayYuan(value)

    private fun normalizedAmountInput(value: String): String? {
        val normalized = value.trim()
            .replace("￥", "")
            .replace("¥", "")
            .replace("元", "")
            .replace(",", "")
            .trim()
        if (normalized.isBlank()) return null
        if (!normalized.matches(Regex("[0-9]+(?:\\.[0-9]{0,2})?"))) return null
        return normalized.removeSuffix(".")
    }

    private fun formatYuan(fen: Long): String {
        return BigDecimal(fen)
            .movePointLeft(2)
            .stripTrailingZeros()
            .toPlainString()
    }

    private fun looksLikeAmountText(value: String): Boolean = normalizedAmountInput(value) != null

    private fun replaceFirstTag(source: String, tag: String, value: String): String {
        return replaceFirstTagRaw(source, tag, escapeXml(value))
    }

    private fun replaceFirstTagRaw(source: String, tag: String, value: String): String =
        EditMessageXml.replace(source, tag, value, ChatRecordStore.MAX_CONTENT)

    private fun xmlSection(source: String, tag: String): String {
        val element = EditMessageXml.element(source, tag) ?: return ""
        return source.substring(element.start, element.end)
    }

    private fun xmlTag(source: String, tag: String): String {
        val element = EditMessageXml.element(source, tag) ?: return ""
        if (element.empty) return ""
        return EditMessageXml.text(source.substring(element.innerStart, element.innerEnd), ::unescapeXml)
    }

    private fun firstNotBlank(vararg values: String): String {
        return values.firstOrNull { it.isNotBlank() }.orEmpty()
    }

    private fun escapeXml(value: String): String {
        var encodedLength = 0L
        for (character in value) {
            encodedLength += when (character) { '&' -> 5; '<', '>' -> 4; else -> 1 }
            require(encodedLength <= ChatRecordStore.MAX_CONTENT)
        }
        return value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
    }

    private fun unescapeXml(value: String): String {
        return value
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
    }

}
