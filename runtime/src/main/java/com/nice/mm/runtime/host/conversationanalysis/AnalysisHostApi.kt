package com.nice.mm.runtime.host.conversationanalysis

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.HostDirectory
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.payment.PaymentImageSender
import java.io.File

internal class AnalysisHostApi(
    val feature: FeatureContext,
    val application: Application,
    val directory: HostDirectory,
) {
    internal val avatars by lazy { AnalysisAvatarLoader(this) }
    private val account = directory.account()
    private val imageSender =
        PaymentImageSender(feature, application, 3180L, application.classLoader)

    fun requireWorker() {
        HostEnvironment.requireWorker()
        check(feature.isActive) { "群聊分析已关闭" }
        ensureAccount()
    }

    fun groupTitle(talker: String): String {
        requireWorker()
        return directory.groupTitle(talker).ifBlank { talker }
    }

    fun selfId(): String {
        requireWorker()
        return account
    }

    fun groups(): List<Pair<String, String>> {
        requireWorker()
        return directory.analysisGroups(200).map { it.getValue("talker") to it.getValue("title") }
    }

    fun groupMemberCount(talker: String): Int {
        requireWorker()
        return directory.members(talker).asSequence().filter(String::isNotBlank).distinct().count()
    }

    fun memberName(talker: String, member: String): String {
        requireWorker()
        return directory.memberDisplayName(talker, member)
    }

    fun summary(talker: String, start: Long, end: Long): ConversationAnalysisSummary {
        requireWorker()
        val row = directory.analysisSummary(talker, start, end, account)
        fun n(k: String) = (row[k] as? Number)?.toLong() ?: 0L
        return ConversationAnalysisSummary(
            talker,
            n("historyTotal"),
            n("periodTotal").toInt(),
            n("speakers").toInt(),
            n("textCount").toInt(),
            n("questionCount").toInt(),
            n("laughCount").toInt(),
            groupMemberCount(talker),
            n("activeMembers").toInt(),
        )
    }

    fun activityCounts(talker: String, start: Long, end: Long): Pair<Int, Int> {
        requireWorker()
        val speakers =
            directory.analysisRanking(talker, start, end, account).count {
                (it["count"] as? Number)?.toLong()?.let { count -> count > 0 } == true
            }
        return speakers to groupMemberCount(talker)
    }

    fun ranking(talker: String, start: Long, end: Long): List<ConversationRankingRow> {
        requireWorker()
        return directory.analysisRanking(talker, start, end, account).take(10).mapNotNull { row ->
            val id = row["sender"] as? String ?: return@mapNotNull null
            val count = (row["count"] as? Number)?.toInt() ?: return@mapNotNull null
            ConversationRankingRow(
                id,
                count,
                directory.memberDisplayName(talker, id).ifBlank { "群成员" },
            )
        }
    }

    fun messages(talker: String, start: Long, end: Long, limit: Int): List<Map<String, Any>> {
        requireWorker()
        return directory.analysisMessages(talker, start, end, limit)
    }

    fun sendScreenshot(file: File, talkers: List<String>): Boolean {
        requireWorker()
        if (!file.isFile || talkers.isEmpty() || talkers.size > 9) return false
        for (id in talkers) {
            ensureAccount()
            if (!feature.isActive || !imageSender.send(id, file.absolutePath)) return false
        }
        return true
    }

    fun isActive() = feature.isActive

    private fun ensureAccount() {
        if (directory.account() != account) {
            feature.requestReinstallation()
            throw java.util.concurrent.RejectedExecutionException("Analysis account changed")
        }
    }
}
