package com.nice.mm.runtime.features.transfer

import android.app.Application
import android.text.TextUtils
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.lifecycle.BoundedStateMap
import com.nice.mm.core.lifecycle.StateCapacity
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.payment.*

/** pl automatic transfer behavior, with an independent Nice enable generation and resource ownership. */
class AutoTransferFeature private constructor(
    private val context: FeatureContext,
    application: Application,
    version: Long,
    loader: ClassLoader
) : AutoCloseable {
    private val settings = AutoTransferSettings(context)
    private val directory = PaymentDirectory(context)
    private val queue = PaymentMainQueue.open(context)
    private val handledTransfers = BoundedStateMap<String, Long>(4096, StateCapacity(1024L * 1024)) { key, _ -> 96L + key.length * 2L }
    private val transferApi = WeChatTransferApi(context, version, loader, PaymentNetwork(context, version, loader))
    private val accounts = TransferReceiveAccountStore(context, application, directory, transferApi)
    private val feedback = TransferSuccessFeedback(context, application, version, loader, settings, directory)
    private val ruleResolver = TransferRuleResolver(settings)
    private val records = TransferRecords(context, application)
    private val token = Any()
    @Volatile private var closed = false
    private var handledCleanupStarted = false
    private var lastHandledCleanupNanos = 0L
    private data class TransferAttempt(val success: Boolean, val failure: String = "")
    init {
        context.own(this)
        TransferMessageObserver(context, version, loader, directory) { handleMessage(it, token) }
    }
    private fun isCurrent(value: Any): Boolean = value === token && !closed && context.isActive() && settings.isEnabled()
    private fun handleMessage(message: TransferObservedMessage, token: Any) {
        if (!isCurrent(token) || message.outgoing) return
        val rawContent = message.content
        val info = TransferMessageParser.parse(rawContent, message.sender)
        if (info == null) {
            return
        }
        if (!info.pending) {
            return
        }

        // 微信重启/登录时可能重新分发历史待收款消息。不要把历史消息当成新转账再次提交，
        // 否则会触发一次无效的 remittance 请求并由微信弹出 (1,-7) 连接失败提示。
        var messageTime = message.createTime
        if (messageTime in 1L until 100_000_000_000L) messageTime *= 1000L
        val now = System.currentTimeMillis()
        if (messageTime > 0L && now - messageTime > TRANSFER_FRESHNESS_MS) {
            return
        }

        val selfWxId = directory.account()
        if (info.receiverUsername.isNotBlank() && selfWxId.isNotBlank() && info.receiverUsername != selfWxId) return
        if (selfWxId.isNotBlank() && info.payerUsername == selfWxId) return
        val rule = ruleResolver.resolve(message.talker, info.payerUsername.ifBlank { message.sender })
        if (!rule.enabled || !markTransferOnce(info)) return
        val rejectReason = rejectReason(rule, info, message)
        val delay = rule.nextDelayMillis()
        val action = {
            if (isCurrent(token)) {
                if (rejectReason == null) receiveTransfer(rule, message, info, token)
                else if (rule.refundRejected) refundTransfer(message, info, rejectReason, token)
            }
        }
        if (delay > 0L) {
            if (!queue.post("transfer:${transferKey(info)}", delay) {
                try { context.submit { action() } }
                catch (failure: RuntimeException) { context.report(failure) }
            }) logError("schedule", null)
        } else action()
    }
    private fun rejectReason(
        rule: TransferEffectiveRule,
        info: TransferMessageInfo,
        message: TransferObservedMessage
    ): String? {
        val payer = info.payerUsername.ifBlank { message.sender }
        val talker = message.talker
        val group = message.group || talker.endsWith("@chatroom")
        if (rule.isInQuietTime()) return "当前处于禁收时段"
        when (rule.listMode) {
            1 -> {
                val allowed = idInList(payer, rule.whitelist) || (group && idInList(talker, rule.whitelist))
                if (!allowed) return "非白名单"
            }
            2 -> {
                val blocked = idInList(payer, rule.blacklist) || (group && idInList(talker, rule.blacklist))
                if (blocked) return "黑名单"
            }
        }

        if (rule.amountEnabled) {
            val limit = rule.amountValue.toDoubleOrNull() ?: 0.0
            val matched = when (rule.amountCondition) {
                0 -> info.amount > limit
                2 -> kotlin.math.abs(info.amount - limit) < 0.01
                else -> info.amount < limit
            }
            val action = rule.amountAction
            if (action == 0 && matched) return "金额规则"
            if (action == 1 && !matched) return "金额规则"
        }

        val keywordMode = rule.keywordMode
        val hasKeyword = TransferMessageParser.containsKeywords(info.rawXml, rule.keywords)
        if (keywordMode == 1 && !hasKeyword) return "缺少关键词"
        if (keywordMode == 2 && hasKeyword) return "关键词规则"
        return null
    }

    private fun receiveTransfer(
        rule: TransferEffectiveRule,
        message: TransferObservedMessage,
        info: TransferMessageInfo,
        token: Any
    ) {
        if (!isCurrent(token)) return
        val selectedKey = rule.receiveAccount
        if (selectedKey == TransferReceiveAccountStore.DEFAULT_KEY) {
            finishReceive(rule, message, info, null, token)
            return
        }
        val cachedAccount = accounts.find(selectedKey)
        if (cachedAccount != null) {
            finishReceive(rule, message, info, cachedAccount, token)
            return
        }
        val api = transferApi
        if (!api.canQuery()) {
            finishReceive(rule, message, info, null, token)
            return
        }
        val started = api.query(
            TransferQueryParams(
                transactionId = info.transactionId,
                transId = info.transId,
                invalidTime = info.invalidTime,
                groupUsername = if (message.talker.endsWith("@chatroom")) message.talker else "",
                transferAttach = info.transferAttach
            )
        ) { result ->
            if (!isCurrent(token)) return@query
            val accounts = if (result != null && result.errorCode == 0) {
                accounts.captureResponse(result.response)
            } else {
                emptyList()
            }
            val matched = TransferReceiveAccountStore.find(accounts, selectedKey)
            finishReceive(rule, message, info, matched, token)
        }
        if (!started) {
            finishReceive(rule, message, info, null, token)
        }
    }

    private fun finishReceive(
        rule: TransferEffectiveRule,
        message: TransferObservedMessage,
        info: TransferMessageInfo,
        account: TransferReceiveAccount?,
        token: Any
    ) {
        if (!isCurrent(token)) return
        directory.verifyAccount()
        val epoch = records.prepare()
        val accountId = directory.account()
        val attempt = operateTransfer(message, info, "confirm", account) { confirmed ->
            if (isCurrent(token) && confirmed) {
                directory.verifyAccount()
                records.received("$accountId:${transferKey(info)}", info.totalFee, epoch)
                feedback.onReceived(transferKey(info), message, info, rule)
            }
        }
        if (!attempt.success) {
            logError(
                if (attempt.failure.isBlank()) "自动收款失败" else "自动收款失败: ${attempt.failure}",
                null
            )
        }
        // Queue acceptance is distinct from the operation receipt above.
    }

    private fun refundTransfer(
        message: TransferObservedMessage,
        info: TransferMessageInfo,
        reason: String,
        token: Any
    ) {
        if (!isCurrent(token)) return
        directory.verifyAccount()
        val attempt = operateTransfer(message, info, "refuse", null)
        if (!attempt.success) {
            logError(
                buildString {
                    append("自动退回失败: ")
                    append(reason)
                    if (attempt.failure.isNotBlank()) append("; ").append(attempt.failure)
                },
                null
            )
        }
    }

    private fun operateTransfer(
        message: TransferObservedMessage,
        info: TransferMessageInfo,
        op: String,
        account: TransferReceiveAccount?,
        received: ((Boolean) -> Unit)? = null
    ): TransferAttempt {
        if (TextUtils.isEmpty(info.transactionId) || TextUtils.isEmpty(info.transId)) {
            return TransferAttempt(false, "转账单号缺失")
        }
        val api = transferApi
        if (!api.canOperate()) {
            return TransferAttempt(
                false,
                "转账 API 未就绪"
            )
        }
        val params = TransferOperationParams(
            transactionId = info.transactionId,
            transId = info.transId,
            totalFee = info.totalFee,
            username = info.payerUsername,
            invalidTime = info.invalidTime,
            groupUsername = message.talker.takeIf {
                message.group || it.endsWith("@chatroom")
            }.orEmpty(),
            recvAccountType = account?.accountType ?: 0,
            bindSerial = account?.bindSerial.orEmpty(),
            subRecvChannelId = account?.subChannelId ?: 0L,
            transferAttach = info.transferAttach
        )
        val success = if (op == "refuse") api.refund(params) else api.receive(params, received)
        return TransferAttempt(success, if (success) "" else api.lastFailureReason())
    }

    @Synchronized private fun markTransferOnce(info: TransferMessageInfo): Boolean {
        val key = transferKey(info)
        if (key == "::") return true
        if (key.length > 8192) { logError("identity", null); return false }
        val now = System.nanoTime()
        cleanupHandledTransfers(now)
        return handledTransfers.putIfAbsent(key, now) == null
    }

    private fun cleanupHandledTransfers(now: Long) {
        if (handledTransfers.size < 64 || (handledCleanupStarted &&
                now - lastHandledCleanupNanos < HANDLED_CLEANUP_INTERVAL_NANOS)) return
        handledCleanupStarted = true
        lastHandledCleanupNanos = now
        for (entry in handledTransfers.entries)
            if (now - entry.value > HANDLED_TRANSFER_TTL_NANOS) handledTransfers.remove(entry.key)
    }

    private fun transferKey(info: TransferMessageInfo): String = buildString {
        append(info.transactionId)
        append(':')
        append(info.transId)
        append(':')
        append(info.payerUsername)
    }

    private fun idInList(id: String?, value: String): Boolean {
        if (id.isNullOrBlank()) return false
        return value.split("|", ",", "，", "\n", "\r")
            .any { it.trim() == id }
    }

    private fun logError(stage: String, failure: Throwable?) {
        context.report(failure ?: IllegalStateException("Automatic transfer operation failed"))
    }
    override fun close() {
        closed = true
        try { queue.close() } finally { handledTransfers.close() }
    }
    companion object {
        const val ID = "auto_transfer"
        private const val HANDLED_TRANSFER_TTL_NANOS = 60 * 60 * 1_000_000_000L
        private const val HANDLED_CLEANUP_INTERVAL_NANOS = 60 * 1_000_000_000L
        private const val TRANSFER_FRESHNESS_MS = 2 * 60 * 1000L
        @JvmStatic fun install(feature: FeatureContext, application: Application) {
            feature.requireHostCapability(com.nice.mm.core.host.HostCapability.PAYMENT_AUTO_TRANSFER)
            val host = HostEnvironment.capture(application)
            check(host.process() == "com.tencent.mm" &&
                feature.setting(com.nice.mm.core.feature.AutoTransferSettings.ENABLED))
            AutoTransferFeature(feature, application, host.version(), host.loader())
        }
    }
}
