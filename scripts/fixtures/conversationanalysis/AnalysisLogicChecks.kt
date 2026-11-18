package com.nice.mm.runtime.host.conversationanalysis

import java.time.Instant
import java.util.TimeZone

fun main() {
    TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))
    val now = Instant.parse("2026-11-18T12:34:56Z").toEpochMilli()
    fun instant(value: String) = Instant.parse(value).toEpochMilli()
    check(ConversationAnalysisPeriod.range(1, now).first == instant("2026-11-17T16:00:00Z"))
    check(ConversationAnalysisPeriod.range(-1, now) == instant("2026-11-16T16:00:00Z")..(instant("2026-11-17T16:00:00Z")-1))
    check(ConversationAnalysisPeriod.range(7, now).first == instant("2026-11-15T16:00:00Z"))
    check(ConversationAnalysisPeriod.range(-7, now).first == instant("2026-11-08T16:00:00Z"))
    check(ConversationAnalysisPeriod.range(30, now).first == instant("2026-10-31T16:00:00Z"))
    check(ConversationAnalysisPeriod.range(-30, now).last == instant("2026-10-31T16:00:00Z")-1)
    check(ConversationAnalysisPeriod.range(365, now) == 0L..now)
    fun read(value: String) = ConversationAnalysisStream.read(value.reader().buffered(), {}, {
        ConversationAnalysisStream.Piece(if(it=="finish") "" else it, it=="finish")
    })
    check(read(":ping\r\ndata: 一\r\n\r\ndata: 二\r\n\r\ndata: [DONE]\r\n\r\n") == "一二")
    check(read("data: 一\ndata: 二\n\ndata: finish\n\n") == "一\n二")
    check(runCatching { read("data: 半篇\n\n") }.isFailure)
    check(runCatching { read("data: " + "x".repeat(128 * 1024 + 1)) }.isFailure)
    check(ConversationAnalysisStream.bodyText(42).isEmpty())
    check(ConversationAnalysisStream.bodyText("正文") == "正文")
    var time = 0L
    val updates = mutableListOf<String>()
    val input = "data: x\n\n".repeat(1000) + "data: [DONE]\n\n"
    val output = ConversationAnalysisStream.read(input.reader().buffered(), {}, { ConversationAnalysisStream.Piece(it) }, { time += 1_000_000L; time }) { updates.add(it) }
    check(output.length == 1000 && updates.size == 4)
    var current = true
    check(runCatching { ConversationAnalysisStream.read("data: a\n\ndata: b\n\n".reader().buffered(), { check(current) }, { ConversationAnalysisStream.Piece(it) }) { current = false } }.isFailure)
    println("PASS 日周月历史周期、SSE换行/结束/中断/容量/取消、1000分片4次更新")
}
