package com.nice.mm.runtime.host.conversationanalysis

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostNotReadyException
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.host.MethodDescriptor
import com.nice.mm.runtime.host.HostDirectory
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.payment.PaymentImageSender
import com.nice.mm.runtime.platform.MessageStorage
import java.io.File
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier

internal class AnalysisHostApi(
    val feature: FeatureContext,
    val application: Application,
    val directory: HostDirectory,
) {
    internal val avatars by lazy { AnalysisAvatarLoader(this) }
    private val database = WeakReference(directory.databaseIdentity())
    private val account = directory.account().also { if (it.isBlank()) throw HostNotReadyException() }
    private val profile = feature.hostProfile()
    private val messages = MessageStorage(application.classLoader, profile)
    private val partition = MethodDescriptor.resolve(when (profile) {
        HostProfile.V8078_3180 -> "Lcom/tencent/mm/storage/f9;->Za(Ljava/lang/String;)Ljava/lang/String;"
        HostProfile.V8080_3220 -> "Lcom/tencent/mm/storage/g9;->mb(Ljava/lang/String;)Ljava/lang/String;"
        else -> error("Unsupported analysis host")
    }, application.classLoader).also { check(!Modifier.isStatic(it.modifiers)) }
    private val imageSender =
        PaymentImageSender(feature, application, profile.versionCode(), application.classLoader)

    private fun tableFor(talker: String): String {
        requireWorker()
        require(talker.length <= 512 && (talker.endsWith("@chatroom") || talker.endsWith("@im.chatroom")))
        val table = HostReflection.invoke(partition, messages.get(), talker) as? String ?: throw HostNotReadyException()
        ensureAccount()
        return table
    }

    fun requireWorker() {
        HostEnvironment.requireWorker()
        check(feature.isActive) { "群聊分析已关闭" }
        ensureAccount()
    }

    fun groupTitle(talker: String): String {
        requireWorker()
        return directory.groupTitle(talker).ifBlank { talker }.also { ensureAccount() }
    }

    fun selfId(): String {
        requireWorker()
        return account
    }

    fun groups(): List<Pair<String, String>> {
        requireWorker()
        return directory.analysisGroups(200).map { it.getValue("talker") to it.getValue("title") }.also { ensureAccount() }
    }

    fun friends(): List<Pair<String, String>> {
        requireWorker()
        val rows = directory.analysisFriends(200).map { it.getValue("talker") to it.getValue("title") }
        ensureAccount()
        return rows
    }

    fun groupMemberCount(talker: String): Int {
        requireWorker()
        return directory.members(talker).asSequence().filter(String::isNotBlank).distinct().count().also { ensureAccount() }
    }

    fun memberName(talker: String, member: String): String {
        requireWorker()
        return directory.memberDisplayName(talker, member).also { ensureAccount() }
    }

    fun summary(talker: String, start: Long, end: Long): ConversationAnalysisSummary {
        val row = directory.analysisSummary(talker, start, end, account, tableFor(talker))
        fun n(k: String) = (row[k] as? Number)?.toLong() ?: 0L
        return ConversationAnalysisSummary(
            talker,
            n("historyTotal"),
            n("periodTotal").toInt(),
            n("speakers").toInt(),
            groupMemberCount(talker),
        ).also { ensureAccount() }
    }

    fun ranking(talker: String, start: Long, end: Long): List<ConversationRankingRow> {
        val rows = directory.analysisRanking(talker, start, end, account, tableFor(talker))
        ensureAccount()
        return rows.take(10).mapNotNull { row ->
            val id = row["sender"] as? String ?: return@mapNotNull null
            val count = (row["count"] as? Number)?.toInt() ?: return@mapNotNull null
            ConversationRankingRow(
                id,
                count,
                directory.memberDisplayName(talker, id).ifBlank { "群成员" },
            )
        }.also { ensureAccount() }
    }

    fun messages(talker: String, start: Long, end: Long, limit: Int): List<Map<String, Any>> {
        return directory.analysisMessages(talker, start, end, limit, tableFor(talker)).also { ensureAccount() }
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
        check(feature.isActive) { "群聊分析已关闭" }
        if (database.get() !== directory.databaseIdentity() || directory.account() != account) {
            feature.requestReinstallation()
            throw java.util.concurrent.RejectedExecutionException("Analysis account changed")
        }
    }
}
