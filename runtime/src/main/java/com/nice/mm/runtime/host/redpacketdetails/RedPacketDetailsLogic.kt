package com.nice.mm.runtime.host.redpacketdetails

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.json.JSONObject

/** Source arithmetic, accepted epoch ranges, local date rules and literal display strings. */
internal object RedPacketDetailsLogic {
    val millisRange = 1262304000000L..4102444800000L
    private val secondsRange = 1262304000L..4102444800L
    private val day = DateTimeFormatter.ofPattern("HH:mm:ss")
    private val year = DateTimeFormatter.ofPattern("M月d日 HH:mm:ss")
    private val other = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm:ss")
    private val short = DateTimeFormatter.ofPattern("HH:mm")
    private val yearShort = DateTimeFormatter.ofPattern("M月d日 HH:mm")
    private val otherShort = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm")
    private val whitespace = Regex("\\s+")
    fun format(timestamp: Long): String {
        val date = LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp), ZoneId.systemDefault())
        val today = LocalDate.now()
        return date.format(when { date.toLocalDate() == today -> day; date.year == today.year -> year; else -> other })
    }
    fun number(value: Number): Long? {
        val raw = value.toLong()
        return when (raw) { in secondsRange -> raw * 1000L; in millisRange -> raw; else -> null }
    }
    fun string(value: String): Long? {
        val clean = value.trim()
        if (clean.length != 10 && clean.length != 13 || !clean.all { it.isDigit() }) return null
        val raw = clean.toLongOrNull() ?: return null
        return if (clean.length == 10) raw.takeIf { it in secondsRange }?.times(1000L) else raw.takeIf { it in millisRange }
    }
    fun candidates(timestamp: Long): Set<String> {
        val date = LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp), ZoneId.systemDefault())
        val today = LocalDate.now()
        return linkedSetOf(date.format(short)).apply {
            if (date.toLocalDate() != today) { add(date.format(yearShort)); if (date.year != today.year) add(date.format(otherShort)) }
        }
    }
    fun normalize(text: CharSequence?) = text?.toString()?.trim()?.replace(whitespace, " ").orEmpty()
    fun process(json: JSONObject) {
        val totalAmount = json.optInt("totalAmount", 0)
        val totalNum = json.optInt("totalNum", 0)
        val recNum = json.optInt("recNum", 0)
        val recAmount = json.optInt("recAmount", 0)
        if (totalAmount <= 0 && totalNum <= 0) return
        val remaining = (totalAmount - recAmount) / 100.0
        val title = buildString {
            append("金额:").append(recAmount / 100.0).append('/').append(totalAmount / 100.0).append("元\n")
            append("数量:").append(recNum).append('/').append(totalNum)
            if (remaining > 0.0) append("\n剩余:").append(remaining).append("元")
        }
        json.put("headTitle", title)
    }
}
