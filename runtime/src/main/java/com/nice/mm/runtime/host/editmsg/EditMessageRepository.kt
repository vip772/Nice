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
    val hasBackup: Boolean
)

data class EditMessageUpdate(
    val success: Boolean,
    val requiresReload: Boolean = false,
    val msgId: Long = 0L,
    val isTransfer: Boolean = false,
    val oldContent: String = "",
    val newContent: String = "",
    val oldDisplayText: String = "",
    val newDisplayText: String = ""
)

internal class EditMessageRepository(private val store: ChatRecordStore, private val backups: MessageOriginals) {
    fun editableMessage(msgId: Long): EditableChatMessage? {
        val message = store.message(msgId) ?: return null
        if (!isEditableMessage(message)) return null
        val body = message.bodyContent()
        val quote = message.isQuote()
        val transfer = message.isTransfer()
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
            hasBackup = backups.contains(message.msgId)
        )
    }

    fun save(msgId: Long, newReplyText: String, newQuotedText: String): Boolean {
        return saveWithResult(msgId, newReplyText, newQuotedText).success
    }

    fun saveWithResult(
        msgId: Long,
        newReplyText: String,
        newQuotedText: String,
        nativeMessage: Any? = null
    ): EditMessageUpdate {
        val message = store.message(msgId) ?: return EditMessageUpdate(false)
        if (!isEditableMessage(message)) return EditMessageUpdate(false)
        val oldContent = message.content
        backupOriginal(message)
        val newBody = when {
            message.isTransfer() -> updateTransferBody(message.bodyContent(), newReplyText) ?: return EditMessageUpdate(false)
            message.isQuote() -> updateQuoteBody(message.bodyContent(), newReplyText, newQuotedText)
            else -> newReplyText
        }
        val newContent = withOriginalPrefix(message, newBody)
        require(newContent.length <= ChatRecordStore.MAX_CONTENT)
        val write = updateMessageContent(message, newContent, nativeMessage)
        if (write.success && message.isQuote() && newQuotedText.isNotBlank()) {
            bestEffort { cascadeUpdateOriginalQuote(message, newQuotedText) }
        }
        if (write.success) {
            bestEffort { syncConversationPreview(message, newContent) }
        }
        return EditMessageUpdate(
            success = write.success,
            requiresReload = write.success && !write.notified,
            msgId = message.msgId,
            isTransfer = message.isTransfer(),
            oldContent = oldContent,
            newContent = newContent,
            oldDisplayText = displayTextForContent(message, oldContent),
            newDisplayText = displayTextForContent(message, newContent)
        )
    }

    fun restore(msgId: Long): Boolean {
        return restoreWithResult(msgId).success
    }

    fun restoreWithResult(msgId: Long, nativeMessage: Any? = null): EditMessageUpdate {
        val original = backups.read(msgId) ?: return EditMessageUpdate(false)
        val message = store.message(msgId) ?: return EditMessageUpdate(false)
        val oldContent = message.content
        val write = updateMessageContent(message, original, nativeMessage)
        if (write.success) {
            bestEffort { syncConversationPreview(message, original) }
            bestEffort { backups.remove(msgId) }
        }
        return EditMessageUpdate(
            success = write.success,
            requiresReload = write.success && !write.notified,
            msgId = message.msgId,
            isTransfer = message.isTransfer(),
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
    private fun isEditableMessage(message: WeChatMessage): Boolean {
        return message.isText() || message.isQuote() || message.isTransfer()
    }

    private fun backupOriginal(message: WeChatMessage) { backups.saveOriginal(message.msgId, message.content) }

    private data class MessageWriteResult(val success: Boolean, val notified: Boolean)

    private fun updateMessageContent(
        message: WeChatMessage,
        content: String,
        nativeMessage: Any? = null
    ): MessageWriteResult {
        val database = store
        if (database.updateNativeMessageContent(message, content, nativeMessage)) {
            return MessageWriteResult(success = true, notified = true)
        }
        val values = ContentValues().apply {
            put("content", content)
        }
        val tables = linkedSetOf<String>()
        database.messageTableForTalker(message.talker).takeIf { it.isNotBlank() }?.let { tables += it }
        tables += "message"
        for (table in tables) {
            val rows = database.update(table, values, "msgId=? AND content=?", arrayOf(message.msgId.toString(), message.content))
            if (rows > 0) return MessageWriteResult(success = true, notified = false)
        }
        return MessageWriteResult(success = false, notified = false)
    }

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
        database.update("rconversation", values, "username=?", arrayOf(message.talker))
    }

    private fun cascadeUpdateOriginalQuote(quoteMessage: WeChatMessage, newQuotedText: String) {
        val svrid = getQuoteSvrId(quoteMessage.bodyContent())
        if (svrid <= 0L) return
        val original = store.byServerId(quoteMessage.talker, svrid)
            ?: store.byServerId(svrid)
            ?: return
        if (!isEditableMessage(original)) return
        backupOriginal(original)
        val newBody = if (original.isQuote()) {
            updateQuoteBody(original.bodyContent(), xmlTag(original.bodyContent(), "title"), newQuotedText)
        } else {
            newQuotedText
        }
        updateMessageContent(original, withOriginalPrefix(original, newBody))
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
            message.isTransfer() -> transferDisplayText(body)
            message.isQuote() -> quoteDisplayText(body)
            else -> body
        }
    }

    private fun bodyContentFor(message: WeChatMessage, content: String): String {
        val prefixEnd = content.indexOf(":\n")
        return if (message.isGroupChat() && prefixEnd > 0) {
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
                updated = updated.replace(refer, referUpdated)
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
        val refContent = xmlRawTag(refer, "content")
        val refType = xmlTag(refer, "type")
        if (refType == "49" || refType == "57") {
            val nested = unescapeXml(refContent)
            val nestedTitle = xmlTag(nested, "title")
            if (nestedTitle.isNotBlank()) return nestedTitle
        }
        return firstNotBlank(
            unescapeXml(refContent),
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

    private fun replaceTagIfPresent(source: String, tag: String, value: String): String {
        if (source.isBlank()) return source
        val regex = Regex("<$tag(?:\\s[^>]*)?>(.*?)</$tag>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        return regex.replace(source) { match ->
            val full = match.value
            val prefixEnd = full.indexOf('>')
            val prefix = full.substring(0, prefixEnd + 1)
            prefix + escapeXml(value) + "</$tag>"
        }
    }

    private fun updateReferContent(refer: String, newText: String): String {
        val rawContent = xmlRawTag(refer, "content")
        if (rawContent.isBlank()) return refer
        val escapedText = escapeXml(newText)
        val newContent = when {
            rawContent.contains("&lt;title&gt;", ignoreCase = true) &&
                rawContent.contains("&lt;/title&gt;", ignoreCase = true) -> {
                Regex("&lt;title&gt;.*?&lt;/title&gt;", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .replace(rawContent) { "&lt;title&gt;$escapedText&lt;/title&gt;" }
            }
            rawContent.contains("<title>", ignoreCase = true) &&
                rawContent.contains("</title>", ignoreCase = true) -> {
                Regex("<title>.*?</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .replace(rawContent) { "<title>$escapedText</title>" }
            }
            else -> escapedText
        }
        return replaceFirstTagRaw(refer, "content", newContent)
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

    private fun amountTextToDisplayYuan(value: String): String? {
        val normalized = value.replace(",", "")
        val numeric = Regex("[0-9]+(?:\\.[0-9]{1,2})?").find(normalized)?.value ?: return null
        return amountInputToDisplayYuan(numeric)
    }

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

    private fun looksLikeAmountText(value: String): Boolean {
        val normalized = value.trim().replace(",", "")
        return value.contains("￥") ||
            value.contains("¥") ||
            value.contains("元") ||
            normalized.matches(Regex("[0-9]+(?:\\.[0-9]{1,2})?"))
    }

    private fun replaceFirstTag(source: String, tag: String, value: String): String {
        return replaceFirstTagRaw(source, tag, escapeXml(value))
    }

    private fun replaceFirstTagRaw(source: String, tag: String, value: String): String {
        if (source.isBlank()) return source
        val regex = Regex("<$tag(?:\\s[^>]*)?>(.*?)</$tag>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val match = regex.find(source) ?: return source
        val full = match.value
        val prefixEnd = full.indexOf('>')
        val prefix = full.substring(0, prefixEnd + 1)
        val suffix = "</$tag>"
        return source.replaceRange(match.range, prefix + value + suffix)
    }

    private fun xmlSection(source: String, tag: String): String {
        if (source.isBlank()) return ""
        val regex = Regex("<$tag(?:\\s[^>]*)?>(.*?)</$tag>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        return regex.find(source)?.value.orEmpty()
    }

    private fun xmlTag(source: String, tag: String): String {
        if (source.isBlank()) return ""
        val regex = Regex("<$tag(?:\\s[^>]*)?>(.*?)</$tag>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val value = regex.find(source)?.groupValues?.getOrNull(1).orEmpty()
        return unescapeXml(value.removePrefix("<![CDATA[").removeSuffix("]]>"))
    }

    private fun xmlRawTag(source: String, tag: String): String {
        if (source.isBlank()) return ""
        val regex = Regex("<$tag(?:\\s[^>]*)?>(.*?)</$tag>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        return regex.find(source)?.groupValues?.getOrNull(1)
            ?.removePrefix("<![CDATA[")
            ?.removeSuffix("]]>")
            .orEmpty()
    }

    private fun firstNotBlank(vararg values: String): String {
        return values.firstOrNull { it.isNotBlank() }.orEmpty()
    }

    private fun escapeXml(value: String): String {
        return value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
    }

    private fun unescapeXml(value: String): String {
        return value
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
    }

}
