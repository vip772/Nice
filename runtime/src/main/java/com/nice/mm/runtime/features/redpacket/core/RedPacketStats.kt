package com.nice.mm.runtime.features.redpacket.core

import android.os.Looper
import android.text.TextUtils
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.PaymentConfiguration
import com.nice.mm.core.feature.PaymentStatRecovery
import com.nice.mm.runtime.host.payment.PaymentMainQueue
import com.nice.mm.core.feature.PaymentStatistics
import com.nice.mm.core.feature.PaymentTransactions
import java.util.concurrent.RejectedExecutionException

/** Runtime deduplication stays independent of persistence; counting failure must not repeat replies. */
class RedPacketStats(
    private val featureContext: FeatureContext,
    private val configuration: PaymentConfiguration,
    private val state: RedPacketState
) {
    private val retryQueue = PaymentMainQueue.open(featureContext)
    private val recovery = PaymentStatRecovery { delay, action -> retryQueue.post("statistics-replay", delay, action) }
    init { featureContext.own(recovery) }
    fun incrementSuccess(nativeUrl: String?): Boolean {
        if (!featureContext.isActive || nativeUrl.isNullOrEmpty()) return false
        // Preserve business deduplication independently of persistence retries.
        val first = state.markProcessed(nativeUrl)
        offer("success", nativeUrl, true) { completion ->
            configuration.recordCounter(counterIdentity("success", nativeUrl), true, completion)
        }
        return first
    }
    fun incrementFailure(nativeUrl: String?, fallbackKey: String?): Boolean {
        if (!featureContext.isActive) return false
        val key = if (!TextUtils.isEmpty(nativeUrl)) nativeUrl else fallbackKey
        if (key.isNullOrEmpty()) return false
        val first = state.markFailedNotified("stat:$key")
        offer("failure", key, true) { completion ->
            // Admit the lookup itself into recovery, including statistics-only failure events.
            try {
                featureContext.submit {
                    try {
                        if (hasSuccessRecorded(nativeUrl)) completion.accept(PaymentTransactions.Result.UNCHANGED)
                        else if (!configuration.recordCounter(counterIdentity("failure", key), false, completion))
                            completion.accept(PaymentTransactions.Result.REFUSED)
                    } catch (failure: RuntimeException) {
                        // Persistent event identity makes lost replies safe to repeat.
                        completion.accept(PaymentTransactions.Result.FAILED)
                    }
                }
                true
            } catch (rejected: RejectedExecutionException) { false }
        }
        return first
    }
    fun recordAmount(amount: String?, nativeUrl: String?) {
        if (!featureContext.isActive || nativeUrl.isNullOrEmpty() || amount.isNullOrEmpty()) return
        val fen = PaymentStatistics.amountToFen(amount)
        if (fen <= 0 || state.hasAmountRecorded(nativeUrl)) return
        offer("amount", nativeUrl, true) { completion ->
            configuration.recordAmount(nativeUrl, fen) { result ->
                if (result == PaymentTransactions.Result.COMMITTED || result == PaymentTransactions.Result.UNCHANGED)
                    state.markAmountRecorded(nativeUrl)
                completion.accept(result)
            }
        }
    }
    private fun counterIdentity(kind: String, key: String): String =
        PaymentStatistics.eventIdentity(kind, key)
    private fun offer(kind: String, key: String, idempotent: Boolean, operation: PaymentStatRecovery.Operation) {
        // Capture bounded strings only; counters retain no URL or source identity in their operation.
        if (key.length > 8192) { rejected(); return }
        val identity = counterIdentity(kind, key)
        if (!recovery.offer(identity, idempotent) { completion ->
                operation.submit { result ->
                    if (result != PaymentTransactions.Result.COMMITTED && result != PaymentTransactions.Result.UNCHANGED)
                        rejected()
                    completion.accept(result)
                }
            }) rejected()
    }
    /** Worker only: persistent lookup must not block a Hook or the host main thread. */
    fun hasSuccessRecorded(nativeUrl: String?): Boolean {
        if (nativeUrl.isNullOrEmpty()) return false
        if (state.hasProcessed(nativeUrl) || state.hasAmountRecorded(nativeUrl)) return true
        if (Looper.myLooper() == Looper.getMainLooper())
            throw RejectedExecutionException("Statistics lookup requires worker")
        return featureContext.isActive && configuration.hasAmount(nativeUrl)
    }

    private fun rejected() {
        featureContext.report(RejectedExecutionException("Statistics persistence unavailable"))
    }
}
