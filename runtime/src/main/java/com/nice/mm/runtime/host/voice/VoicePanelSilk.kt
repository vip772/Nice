package com.nice.mm.runtime.host.voice

import com.nice.mm.runtime.config.VoiceBitrate
import com.nice.mm.runtime.host.voice.VoicePlaybackAudio.Companion.MAX_FRAMES
import com.nice.mm.runtime.host.voice.VoicePlaybackAudio.Companion.PCM_FRAME_BYTES
import java.io.File
import java.io.RandomAccessFile
import me.yun.silk.SilkCodec

/** Decode only a private, stable SILK file. JNI has no output limit, so bound writes before each call. */
internal object VoicePanelSilk {
    private const val WINDOW = 2048L
    private const val PEAK = PCM_FRAME_BYTES * MAX_FRAMES

    @JvmOverloads
    fun decode(codec: SilkCodec, source: File, pcm: File, budget: Long, current: () -> Boolean,
               packetLimit: Long = Long.MAX_VALUE): Int {
        // Even the minimum PCM and worst-case subsequent 20 ms encoder output must fit together.
        val maxFrames = (budget - 12 - 2 * 1026) / (PCM_FRAME_BYTES + 1026)
        val header = if (source.inputStream().use { it.read() } == '#'.code) 9L else 10L
        val ends = mutableListOf(header)
        var offset = header
        val stream = VoicePlaybackAudio.silkStats(source, minOf(maxFrames, packetLimit)) { number, size ->
            offset += size
            if (number % WINDOW == 0L) ends.add(offset)
        }
        val packets = stream?.packets ?: throw VoiceLibrary.Problem("语音不完整或超出 HiFi 转码容量")
        fun measured() = VoiceBitrate.average(stream.payload, pcm.length() / PCM_FRAME_BYTES * 20)
        fun convert(input: File, output: File, count: Long) {
            check(current() && !Thread.currentThread().isInterrupted)
            check(codec.silkToPcm(input.path, output.path, 24_000) == 0)
            check(output.length() in count * PCM_FRAME_BYTES..count * PEAK && output.length() % PCM_FRAME_BYTES == 0L)
        }
        if (source.length() + packets * PEAK <= budget) {
            convert(source, pcm, packets)
            check(pcm.length() <= maxFrames * PCM_FRAME_BYTES)
            return measured()
        }
        // Long recordings: include the preceding window to warm the stateful decoder. Discard its
        // measured PCM length (not the nominal packet clock: one packet can contain 1–5 frames).
        if (ends.last() != offset) ends.add(offset)
        val part = File(pcm.parentFile, "window.silk")
        val decoded = File(pcm.parentFile, "window.pcm")
        val buffer = ByteArray(32 * 1024)
        var skip = 0L
        RandomAccessFile(source, "r").use { input ->
            pcm.outputStream().use { out ->
                for (i in 1..ends.lastIndex) {
                    val start = maxOf(0, i - 2)
                    val count = minOf(i * WINDOW, packets) - start * WINDOW
                    val size = ends[i] - ends[start]
                    check(source.length() + header + size + count * PEAK + maxFrames * PCM_FRAME_BYTES <= budget)
                    part.outputStream().use { slice ->
                        input.seek(0)
                        input.readFully(buffer, 0, header.toInt())
                        slice.write(buffer, 0, header.toInt())
                        input.seek(ends[start])
                        var left = size
                        while (left > 0) {
                            check(current())
                            val n = minOf(left, buffer.size.toLong()).toInt()
                            input.readFully(buffer, 0, n)
                            slice.write(buffer, 0, n)
                            left -= n
                        }
                    }
                    convert(part, decoded, count)
                    val bytes = decoded.length() - skip
                    val added = count - if (i > 1) WINDOW else 0L
                    check(bytes in added * PCM_FRAME_BYTES..added * PEAK && pcm.length() + bytes <= maxFrames * PCM_FRAME_BYTES)
                    decoded.inputStream().use { chunk ->
                        chunk.channel.position(skip)
                        while (true) {
                            check(current())
                            val n = chunk.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                        }
                    }
                    skip = bytes
                    check(decoded.delete() && part.delete())
                }
            }
        }
        return measured()
    }
}
