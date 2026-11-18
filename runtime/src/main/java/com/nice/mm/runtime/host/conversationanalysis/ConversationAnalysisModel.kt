package com.nice.mm.runtime.host.conversationanalysis

internal data class ConversationAnalysisSummary(
    val talker: String,
    val historyTotal: Long,
    val periodTotal: Int,
    val periodSpeakers: Int,
    val textCount: Int,
    val questionCount: Int,
    val laughCount: Int,
    val groupMemberCount: Int,
    val activeMemberCount: Int,
    val error: String? = null,
)

internal data class ConversationRankingRow(val sender: String, val count: Int, val name: String)

internal data class ConversationAnalysisDetails(
    val ranking: List<ConversationRankingRow>,
    val error: String? = null,
)

internal class ConversationAnalysisRepository(private val host: AnalysisHostApi) {
    fun loadSummary(talker: String, days: Int): ConversationAnalysisSummary = runCatching {
        val range = ConversationAnalysisPeriod.range(days)
        host.summary(talker, range.first, range.last)
    }
        .getOrElse { ConversationAnalysisSummary(talker, 0, 0, 0, 0, 0, 0, 0, 0, "读取消息统计失败") }

    fun loadRanking(talker: String, days: Int): ConversationAnalysisDetails = runCatching {
        val range = ConversationAnalysisPeriod.range(days)
        ConversationAnalysisDetails(host.ranking(talker, range.first, range.last))
    }
        .getOrElse { ConversationAnalysisDetails(emptyList(), "读取发言排行失败") }
}
