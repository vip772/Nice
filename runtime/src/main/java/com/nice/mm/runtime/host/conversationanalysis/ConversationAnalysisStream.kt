package com.nice.mm.runtime.host.conversationanalysis

import java.io.BufferedReader
import java.io.IOException

/** Bounded SSE framing and throttled snapshots. No UI, connection, or cache ownership here. */
internal object ConversationAnalysisStream {
    const val MAX_RESPONSE_CHARS = 256 * 1024
    private const val MAX_EVENT_CHARS = 128 * 1024
    private const val MAX_LINE_CHARS = 128 * 1024
    private const val UPDATE_INTERVAL_NANOS = 250_000_000L

    data class Piece(val text: String, val finished: Boolean = false)

    fun bodyText(value: Any?): String = value as? String ?: ""

    fun read(
        reader: BufferedReader,
        checkActive: () -> Unit,
        decode: (String) -> Piece,
        clock: () -> Long = System::nanoTime,
        onUpdate: (String) -> Unit = {},
    ): String {
        val text = StringBuilder()
        val event = StringBuilder()
        var lastUpdate = 0L
        var emitted = false
        var terminal = false
        var finished = false

        fun dispatch() {
            if (event.isEmpty()) return
            val payload = event.toString()
            event.setLength(0)
            if (payload.trim() == "[DONE]") {
                terminal = true
                return
            }
            val piece = decode(payload)
            finished = finished || piece.finished
            if (piece.text.isEmpty()) return
            if (text.length.toLong() + piece.text.length > MAX_RESPONSE_CHARS) {
                throw IOException("AI 响应超出长度限制")
            }
            text.append(piece.text)
            val now = clock()
            if (!emitted || now - lastUpdate >= UPDATE_INTERVAL_NANOS) {
                checkActive()
                onUpdate(text.toString())
                emitted = true
                lastUpdate = now
            }
        }

        while (!terminal && !finished) {
            checkActive()
            val line = readBoundedLine(reader) ?: break
            if (line.isEmpty()) {
                dispatch()
            } else if (line.startsWith("data:")) {
                val value = line.substring(5).removePrefix(" ")
                val separator = if (event.isEmpty()) 0 else 1
                if (event.length.toLong() + separator + value.length > MAX_EVENT_CHARS) {
                    throw IOException("AI 流式事件超出长度限制")
                }
                if (separator != 0) event.append('\n')
                event.append(value)
            }
        }
        if (!terminal) dispatch()
        checkActive()
        check(terminal || finished) { "AI 流式响应中断，请重新生成" }
        return text.toString()
    }

    /** Avoid BufferedReader.readLine's unbounded allocation for a hostile/incorrect peer. */
    private fun readBoundedLine(reader: BufferedReader): String? {
        val line = StringBuilder()
        while (true) {
            val next = reader.read()
            if (next < 0) return if (line.isEmpty()) null else line.toString()
            if (next == '\n'.code) return line.toString().removeSuffix("\r")
            if (line.length >= MAX_LINE_CHARS) throw IOException("AI 流式行超出长度限制")
            line.append(next.toChar())
        }
    }
}
