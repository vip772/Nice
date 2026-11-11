package com.nice.mm.runtime.features.transfer

import android.content.Context
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.PaymentReplyCapacity
import com.nice.mm.runtime.features.redpacket.core.RedPacketReplyStep
import com.nice.mm.runtime.features.redpacket.core.RedPacketRuleConfig
import com.nice.mm.runtime.host.payment.*
import java.util.Locale
import kotlin.random.Random

/** Source success feedback without speech or vibration; reply chains have independent feature quotas. */
class TransferSuccessFeedback(
    private val feature: FeatureContext,
    context: Context,
    version: Long,
    loader: ClassLoader,
    private val settings: AutoTransferSettings,
    private val directory: PaymentDirectory
) : AutoCloseable {
    private val queue = PaymentMainQueue.open(feature)
    private val notifier = TransferNotifier(feature, context)
    private val media = PaymentMediaFiles(feature, context)
    private val text = PaymentTextSender(feature, version, loader)
    private val xml = PaymentXmlSender(feature, version, loader)
    private val image = PaymentImageSender(feature, context, version, loader)
    private val voice = PaymentVoiceSender(feature, context, version, loader)
    private val video = PaymentVideoSender(feature, context, version, loader)
    private val emoji = PaymentEmojiSender(feature, version, loader)
    private val file = PaymentFileSender(feature, version, loader)
    private val favorite = PaymentFavoriteSender(feature, context, version, loader, directory)
    private val chains = mutableSetOf<ReplyChain>()
    @Volatile private var closed = false
    init { feature.own(this) }
    fun onReceived(key: String, message: TransferObservedMessage, info: TransferMessageInfo, rule: TransferEffectiveRule) {
        if (closed || !settings.isEnabled()) return
        directory.verifyAccount()
        val receivedAt = System.currentTimeMillis()
        if (rule.notifySystemEnabled || rule.notifyToastEnabled) notifier.sendNotice(
            "自动收款", format(rule.notifyText, message, info, receivedAt),
            format(rule.notifyToastText, message, info, receivedAt), message.talker, key, 300000,
            rule.notifySystemEnabled, rule.notifyToastEnabled, rule.notifySoundEnabled, false,
            if (rule.notifySoundMode == AutoTransferSettings.NOTIFY_SOUND_MODE_CUSTOM) rule.notifySoundUri else "")
        val steps = rule.replyStepsFor(message.group || message.talker.endsWith("@chatroom"))
        if (steps.isEmpty() || message.talker.isBlank()) return
        require(steps.size <= 64)
        val bytes = 512L + (key.length + message.content.length + message.talker.length + message.sender.length) * 2L +
            steps.sumOf { 96L + it.content.length * 2L }
        val chain = ReplyChain(key, message, info, steps, receivedAt, PaymentReplyCapacity.reserve(feature.id(), bytes))
        val accepted = synchronized(chains) { if (closed) false else chains.add(chain) }
        if (accepted) chain.schedule(0) else chain.close()
    }
    private inner class ReplyChain(
        val key: String,
        var message: TransferObservedMessage?,
        var info: TransferMessageInfo?,
        var steps: List<RedPacketReplyStep>,
        val receivedAt: Long,
        val permit: AutoCloseable
    ) : AutoCloseable {
        var stopped = false
        var running = false
        var released = false
        fun schedule(index: Int) {
            val step = synchronized(this) { if (stopped) return; steps.getOrNull(index) }
            if (step == null || !settings.isEnabled()) { close(); return }
            try {
                if (!queue.post("transfer-reply:$key", step.nextDelayMillis().coerceAtLeast(0L)) {
                    try { feature.submit { run(index) } }
                    catch (failure: RuntimeException) { close(); feature.report(failure) }
                }) close()
            } catch (failure: RuntimeException) { close(); feature.report(failure) }
        }
        fun run(index: Int) {
            val step: RedPacketReplyStep
            val currentMessage: TransferObservedMessage
            val currentInfo: TransferMessageInfo
            synchronized(this) {
                if (stopped || !settings.isEnabled()) { close(); return }
                running = true
                step = steps[index]; currentMessage = message!!; currentInfo = info!!
            }
            try {
                directory.verifyAccount()
                if (!sendStep(currentMessage.talker, currentInfo.payerUsername.ifBlank { currentMessage.sender },
                        currentMessage, currentInfo, step, receivedAt))
                    feature.report(IllegalStateException("Transfer reply rejected"))
            } catch (failure: Exception) { feature.report(failure) }
            finally {
                val ended = synchronized(this) { running = false; if (stopped) release(); stopped }
                if (!ended) schedule(index + 1)
            }
        }
        private fun release() {
            if (released) return
            released = true; message = null; info = null; steps = emptyList()
            permit.close()
        }
        override fun close() {
            synchronized(this) { stopped = true; if (!running) release() }
            synchronized(chains) { chains.remove(this) }
        }
    }
    private fun sendStep(talker: String, sender: String, message: TransferObservedMessage,
        info: TransferMessageInfo, step: RedPacketReplyStep, receivedAt: Long): Boolean {
        if (closed || !settings.isEnabled()) return false
        val selected = pick(step.content)
        val formatted = if (step.mode == RedPacketRuleConfig.REPLY_TEXT ||
            step.mode == RedPacketRuleConfig.REPLY_AT_SENDER || step.mode == RedPacketRuleConfig.REPLY_XML)
            format(selected, message, info, receivedAt) else selected
        val atSender = step.mode == RedPacketRuleConfig.REPLY_AT_SENDER || AT_TOKENS.any { selected.contains(it) }
        val cleanText = AT_TOKENS.fold(formatted) { value, token -> value.replace(token, "") }.trim()
        val content = if (step.mode in 3..7) media.resolve(selected) else selected
        return when (step.mode) {
            RedPacketRuleConfig.REPLY_TEXT, RedPacketRuleConfig.REPLY_AT_SENDER ->
                if (atSender && sender.isNotBlank()) text.sendTextWithAtList(talker, cleanText, listOf(sender))
                else text.sendText(talker, cleanText)
            RedPacketRuleConfig.REPLY_IMAGE -> image.send(talker, content)
            RedPacketRuleConfig.REPLY_VOICE -> voice.send(talker, content)
            RedPacketRuleConfig.REPLY_VIDEO -> video.send(talker, content)
            RedPacketRuleConfig.REPLY_EMOJI -> emoji.send(talker, content)
            RedPacketRuleConfig.REPLY_FILE -> file.send(talker, content)
            RedPacketRuleConfig.REPLY_XML -> xml.sendXml(talker, formatted)
            RedPacketRuleConfig.REPLY_FAVORITE -> favorite.send(talker, selected)
            else -> false
        }
    }
    private fun format(
        template: String,
        message: TransferObservedMessage,
        info: TransferMessageInfo,
        receivedAt: Long
    ): String {
        val senderId = info.payerUsername.ifBlank { message.sender }
        val talkerName = displayName(message.talker)
        val senderName = displayMemberName(message.talker, senderId)
        val amount = String.format(Locale.US, "%.2f", info.amount)
        val timeText = PaymentTemplateTimeFormatter.format(
            settings.getString(AutoTransferSettings.KEY_TIME_FORMAT, AutoTransferSettings.DEFAULT_TIME_FORMAT),
            receivedAt
        )
        return template
            .replace("{amount}", amount).replace("{金额}", amount)
            .replace("{talker}", talkerName).replace("{会话}", talkerName)
            .replace("{sender}", senderName).replace("{成员}", senderName)
            .replace("{@sender}", "@$senderName\u2005")
            .replace("{@成员}", "@$senderName\u2005")
            .replace("{@转账的人}", "@$senderName\u2005")
            .replace("{time}", timeText)
    }

    private fun displayName(id: String): String = directory.displayName(id).ifBlank { id }
    private fun displayMemberName(talker: String, sender: String): String =
        (if (talker.endsWith("@chatroom")) directory.memberDisplayName(talker, sender) else directory.displayName(sender)).ifBlank { sender }

    private fun pick(value: String): String {
        val choices = value.split('|').map { it.trim() }.filter { it.isNotBlank() }
        return if (choices.isEmpty()) value.trim() else choices[Random.nextInt(choices.size)]
    }

    override fun close() {
        closed = true
        queue.close()
        val snapshot = synchronized(chains) { chains.toList() }
        snapshot.forEach { chain -> runCatching { chain.close() }.onFailure(feature::report) }
    }
    companion object { private val AT_TOKENS = listOf("{@转账的人}", "{@sender}", "{@成员}") }
}
