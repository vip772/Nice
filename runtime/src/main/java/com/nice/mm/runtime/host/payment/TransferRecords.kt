package com.nice.mm.runtime.host.payment

import android.content.Context
import android.os.Bundle
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.PaymentStatRecovery
import com.nice.mm.core.feature.PaymentStatistics
import com.nice.mm.core.feature.PaymentTransactions
import com.nice.mm.runtime.config.ConfigStore
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.payment.PaymentMainQueue

/** Success receipts only. The epoch is captured before the request, never rebound after a clear. */
class TransferRecords(private val feature: FeatureContext, context: Context) {
    private val resolver = context.applicationContext.contentResolver
    private val queue = PaymentMainQueue.open(feature)
    private val recovery = PaymentStatRecovery({ delay, action -> queue.post("transfer-record-retry", delay, action) }, false)
    init { feature.own(recovery) }
    fun prepare(): String? {
        HostEnvironment.requireWorker()
        if (!feature.isActive) return null
        return try {
            val reply = resolver.call(ConfigStore.URI, "transfer-record-snapshot", null, null)
            reply?.takeIf { it.getBoolean("ok") }?.getString("epoch")?.takeIf { it.length == 36 }
                ?: throw IllegalStateException("Transfer record epoch unavailable")
        } catch (failure: RuntimeException) { feature.report(failure); null }
    }
    fun received(key: String, fen: Int, epoch: String?) {
        HostEnvironment.requireWorker()
        if (!feature.isActive || epoch == null || fen <= 0) return
        require(key.length <= 8192)
        val identity = PaymentStatistics.amountIdentity("transfer:$key")
        val pending = PaymentStatistics.amountIdentity("$epoch:$identity")
        if (!recovery.offer(pending, true) { completion ->
            try {
                feature.submit {
                    val result = try {
                        val request = Bundle().apply {
                            putString("identity", identity); putInt("fen", fen); putString("epoch", epoch)
                        }
                        val reply = if (feature.isActive) resolver.call(ConfigStore.URI, "transfer-record", null, request) else null
                        if (reply?.getBoolean("ok") == true) PaymentTransactions.Result.COMMITTED
                        else PaymentTransactions.Result.REFUSED
                    } catch (failure: RuntimeException) { feature.report(failure); PaymentTransactions.Result.FAILED }
                    completion.accept(result)
                    if (result != PaymentTransactions.Result.COMMITTED && feature.isActive)
                        feature.report(IllegalStateException("Transfer record persistence unavailable"))
                }
                true
            } catch (_: java.util.concurrent.RejectedExecutionException) { false }
        }) feature.report(java.util.concurrent.RejectedExecutionException("Transfer record capacity"))
    }
}
