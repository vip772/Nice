package com.nice.mm.runtime.host.voice

import com.nice.mm.runtime.config.VoiceBitrate
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.ParcelFileDescriptor
import com.nice.mm.core.feature.VoicePlaybackTakeoverSettings
import com.nice.mm.core.feature.VoicePreviewSettings
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.runtime.host.HostEnvironment
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.RejectedExecutionException
import me.yun.silk.SilkCodec

/** Worker-only preparation. One owner has at most two created audio files; source is read-only. */
internal class VoicePlaybackAudio(private val directory: File, private val codec: () -> SilkCodec) {
    data class Facts(val format: String, val duration: Int = 0, val sampleRate: Int = 0, val silkBps: Int = 0)
    class Unavailable(val note: String) : IOException(note)
    @Volatile private var work: File? = null
    @Volatile private var overflow: AutoCloseable? = null

    @JvmOverloads
    fun prepare(
        source: File,
        current: () -> Boolean,
        reserveScratch: ((Long) -> Unit)? = null,
        chatOwner: String? = null,
        cached: Facts? = null,
        onTiming: ((Facts) -> Unit)? = null,
        facts: (Facts) -> Unit,
    ): ParcelFileDescriptor {
        HostEnvironment.requireWorker()
        check(current())
        if (source.length() > LIMIT) throw Unavailable("语音超出可试听大小")
        val sourceRate = silkSampleRate(source)
        if (sourceRate == null) {
            // AMR and other platform-supported audio are not SILK and never need a copy or transcode.
            val original = inspect(source)
            facts(original)
            check(current())
            return open(source)
        }
        // The owner already verified this source generation on the worker. A hot
        // reopen does not wait for the 03 copy, packet scan or scratch admission.
        val previous = cached?.takeIf { onTiming != null && it.sampleRate == sourceRate }
        facts(previous ?: Facts("SILK", sampleRate = sourceRate))
        if (previous != null) onTiming?.invoke(previous)
        val native = codec()
        check(current())
        work = directory
        if (directory.exists() && !directory.deleteRecursively()) throw Unavailable("语音临时文件清理失败")
        if (!directory.mkdirs()) throw Unavailable("语音临时目录不可用")
        // One boundary walk for timing, decoder admission and the private input.
        val (input, stream) = silkInput(source, directory,
            timer = native.takeIf { onTiming != null && previous == null }, current = current)
        check(current())
        val duration = when {
            previous != null -> previous.duration
            onTiming == null -> native.getDuration(input.path).toDuration().also {
                facts(Facts("SILK", it, sourceRate))
            }
            stream.frames > 0 && sourceRate > 0 -> {
                val ms = stream.frames * 20
                val measured = Facts("SILK", ms, sourceRate, VoiceBitrate.average(stream.payload, ms.toLong()))
                facts(measured)
                onTiming(measured)
                ms
            }
            else -> 0
        }
        check(current())
        val mp3 = File(directory, "audio.mp3")
        val packets = stream.packets
        stream.reserveMp3Scratch { extra ->
            when {
                reserveScratch != null -> reserveScratch(extra) // Panel owns both MP3 and PCM scratch.
                chatOwner != null -> {
                    check(overflow == null)
                    overflow = reserveChatOverflow(chatOwner, extra, source, input)
                }
                else -> throw Unavailable("SILK 转换所需临时空间超限")
            }
        }
        if (native.silkToMp3(input.path, mp3.path, SAMPLE_RATE) == 0 && validOutput(mp3)) {
            val output = try { inspect(mp3).takeIf { it.format == "MP3" } }
                catch (_: Unavailable) { null }
            if (output != null) {
                check(current())
                // A packet can carry 1–5 frames. Never use the native packet clock or
                // the MP3 byte count as the original SILK rate.
                facts(Facts("SILK", output.duration.takeIf { it > 0 } ?: duration, sourceRate,
                    VoiceBitrate.average(stream.payload, output.duration.toLong())))
                if (input != source && !input.delete()) throw Unavailable("语音临时文件清理失败")
                return open(mp3)
            }
        }
        if (mp3.exists() && !mp3.delete()) throw Unavailable("语音临时文件清理失败")
        check(current())
        // Do not decode if even one frame per packet cannot fit a WAV. At this packet
        // count the MP3 peak is already below LIMIT, so only one scratch lease is needed.
        val pcmMinimum = packets * PCM_FRAME_BYTES
        val pcmPeak = pcmMinimum * MAX_FRAMES
        if (pcmMinimum + WAV_HEADER_BYTES > LIMIT ||
            (reserveScratch == null && pcmPeak + WAV_HEADER_BYTES > LIMIT))
            throw Unavailable("SILK 解码失败或超出可试听大小")
        if (pcmPeak > LIMIT) checkNotNull(reserveScratch)(pcmPeak - LIMIT)
        val pcm = File(directory, "audio.pcm")
        if (native.silkToPcm(input.path, pcm.path, SAMPLE_RATE) != 0)
            throw Unavailable("SILK 解码失败")
        val length = pcm.length()
        if (length !in 2..(LIMIT - WAV_HEADER_BYTES) || length % 2 != 0L)
            throw Unavailable("SILK 解码输出无效")
        val pcmMs = (length * 1000 / PCM_BYTES_PER_SECOND).toDuration()
        facts(Facts("SILK", pcmMs, sourceRate, VoiceBitrate.average(stream.payload, pcmMs.toLong())))
        // Retire the compatibility input before creating a second PCM-sized file.
        if (input != source && !input.delete()) throw Unavailable("语音临时文件清理失败")
        return openWave(pcm, current)
    }
    internal fun openWave(pcm: File, current: () -> Boolean): ParcelFileDescriptor {
        val length = pcm.length()
        check(length in 2..(LIMIT - WAV_HEADER_BYTES) && length % 2 == 0L)
        val wav = File(directory, "audio.wav")
        pcm.inputStream().buffered().use { input ->
            DataOutputStream(wav.outputStream().buffered()).use { out ->
                out.writeBytes("RIFF"); out.leInt(length.toInt() + 36); out.writeBytes("WAVEfmt ")
                out.leInt(16); out.leShort(1); out.leShort(1); out.leInt(SAMPLE_RATE)
                out.leInt(PCM_BYTES_PER_SECOND); out.leShort(2); out.leShort(16)
                out.writeBytes("data"); out.leInt(length.toInt())
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    check(current())
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                }
            }
        }
        check(current())
        return open(wav)
    }

    fun verifyMp3(file: File) = inspect(file).format == "MP3"

    private fun inspect(file: File): Facts {
        val reader = MediaExtractor()
        try {
            try { FileInputStream(file).use { reader.setDataSource(it.fd) } }
            catch (_: IllegalArgumentException) { throw Unavailable("音频格式不支持或文件已损坏") }
            catch (_: IOException) { throw Unavailable("音频格式不支持、文件已损坏或无法读取") }
            for (track in 0 until reader.trackCount) {
                val format = reader.getTrackFormat(track)
                val mime = format.getString(MediaFormat.KEY_MIME)?.takeIf { it.startsWith("audio/") } ?: continue
                val label = when (mime) {
                    "audio/mpeg" -> if (rawMp3(file)) "MP3" else "MPEG 音轨"
                    "audio/3gpp", "audio/amr" -> "AMR-NB"
                    "audio/amr-wb" -> "AMR-WB"
                    "audio/mp4a-latm" -> "AAC"
                    "audio/raw" -> if (hasHeader(file, "RIFF", 0) && hasHeader(file, "WAVE", 8)) "WAV" else "PCM"
                    else -> mime.removePrefix("audio/").uppercase(Locale.ROOT).take(48)
                }
                val duration = if (format.containsKey(MediaFormat.KEY_DURATION))
                    (format.getLong(MediaFormat.KEY_DURATION) / 1000).toDuration() else 0
                val rate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE))
                    format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(0) else 0
                return Facts(label, duration, rate)
            }
            throw Unavailable("未识别到可播放的音频轨道")
        } finally { reader.release() }
    }

    fun cleanup() {
        if (clean()) return
        HostEnvironment.requireWorker()
        work?.let {
            if (it.exists() && !it.deleteRecursively()) throw IOException("Voice player temporary cleanup failed")
            work = null
        }
        // Retain the charge until deletion succeeds, including failed conversions.
        overflow?.close()
        overflow = null
    }
    fun clean() = work == null && overflow == null

    private fun open(file: File) = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private fun validOutput(file: File) = file.isFile && file.length() in 1..LIMIT
    private fun Long.toDuration() = takeIf { it in 1..Int.MAX_VALUE.toLong() }?.toInt() ?: 0
    private fun DataOutputStream.leInt(value: Int) = writeInt(Integer.reverseBytes(value))
    private fun DataOutputStream.leShort(value: Int) = writeShort(java.lang.Short.reverseBytes(value.toShort()).toInt())

    companion object {
        private const val LIMIT = VoicePreviewSettings.MAX_AUDIO_BYTES
        private const val SAMPLE_RATE = 24_000
        private const val PCM_BYTES_PER_SECOND = SAMPLE_RATE * 2
        private const val WAV_HEADER_BYTES = 44
        private fun hasHeader(file: File, header: String, offset: Int): Boolean = file.inputStream().use { input ->
            if (offset > 0 && input.skip(offset.toLong()) != offset.toLong()) false
            else header.all { input.read() == it.code }
        }
        internal fun rawAmr(file: File) = hasHeader(file, "#!AMR\n", 0)

        // MediaExtractor reports the track MIME even for MPEG audio in a different container.
        internal fun rawMp3(file: File): Boolean = file.inputStream().use { input ->
            val first = input.read()
            val second = input.read()
            val third = input.read()
            (first == 'I'.code && second == 'D'.code && third == '3'.code) ||
                (first == 0xff && second >= 0 && third >= 0 && (second and 0xe0) == 0xe0 &&
                    (second and 0x18) != 8 && (second and 6) == 2 && (third and 0xf0) != 0xf0 && (third and 12) != 12)
        }
        private const val MAX_PACKET_BYTES = 1024
        private const val SILK_MAGIC = "#!SILK_V3"
        // Both packaged silkToMp3 encoders use 64 kb/s CBR at 24 kHz. A SILK frame
        // spans 20 ms. Keep five frames per packet and room for MP3 padding and flush.
        internal const val MAX_FRAMES = 5
        private const val MP3_FRAME_BYTES = 64_000L / 8 / 50
        private const val MP3_PACKET_BYTES = MP3_FRAME_BYTES * MAX_FRAMES
        private const val MP3_OVERHEAD = 64L * 1024
        internal const val PCM_FRAME_BYTES = PCM_BYTES_PER_SECOND / 50L
        private const val MAX_PACKETS = LIMIT / MP3_FRAME_BYTES
        private const val MAX_OVERFLOW = MAX_PACKETS * MP3_PACKET_BYTES + MP3_OVERHEAD - LIMIT
        // Temporary disk only. Keep this separate from the fixed 20 MiB conversion / export
        // permits: holding space for a long conversion must not admit a second normal job.
        private val LONG_MP3 = ResourceBudget(mapOf(
            VoicePreviewSettings.ID to MAX_OVERFLOW, VoicePlaybackTakeoverSettings.ID to MAX_OVERFLOW))

        internal fun reserveChatOverflow(owner: String, extra: Long, source: File, input: File): AutoCloseable? {
            // A read-only source uses no private space. A converted or 03-compatible copy does.
            val occupied = if (input == source) 0L else input.length()
            check(occupied in 0..LIMIT)
            val over = extra - (LIMIT - occupied)
            if (over <= 0) return null
            return try { LONG_MP3.reserve(owner, over) }
            catch (_: RejectedExecutionException) { throw Unavailable("SILK 转换所需临时空间超限") }
        }

        internal data class SilkInput(val file: File, val stats: SilkStats)
        internal data class SilkStats(val packets: Long, val payload: Long, val frames: Int) {
            // Reserve the five-frame peak only at the write boundary. The measured output
            // must still fit LIMIT; preserve the panel's own reservation and error policy.
            fun reserveMp3Scratch(reserve: (Long) -> Unit) {
                val extra = packets * MP3_PACKET_BYTES + MP3_OVERHEAD - LIMIT
                if (extra > 0) reserve(extra)
            }
        }
        // Windowed PCM and encoder checks accept only already-normalized inputs.
        internal fun silkStats(
            file: File, packetLimit: Long, boundary: ((Long, Int) -> Unit)? = null,
        ): SilkStats? = try {
            readSilk(file, packetLimit, boundary, null, null, null).stats
        } catch (_: Unavailable) { null }

        internal fun silkInput(source: File, directory: File, timer: SilkCodec? = null,
                               packetLimit: Long = MAX_PACKETS, current: () -> Boolean): SilkInput =
            readSilk(source, packetLimit, null, directory, timer, current)

        private const val WECHAT_END = 0x8000
        private const val STANDARD_END = 0xffff

        private fun readSilk(
            source: File, packetLimit: Long, boundary: ((Long, Int) -> Unit)?,
            directory: File?, timer: SilkCodec?, current: (() -> Boolean)?,
        ): SilkInput = FileInputStream(source).use { raw ->
            val size = raw.channel.size()
            if (size > LIMIT) throw Unavailable("语音超出可试听大小")
            val input = DataInputStream(raw.buffered())
            val marker = silkHeader(input) ?: throw Unavailable("SILK 文件头无法识别")
            val header = SILK_MAGIC.length + if (marker == 0) 0 else 1
            val payload = ByteArray(MAX_PACKET_BYTES)
            var packets = 0L
            var bytes = 0L
            var frames = 0
            var timing = timer
            var trim = false
            while (true) {
                val low = input.read()
                if (low < 0) break
                val high = input.read()
                if (high < 0) throw Unavailable("SILK 分包长度不完整，请确认语音已下载完毕")
                val length = low or (high shl 8)
                if (length == 0 || length == WECHAT_END || length == STANDARD_END) {
                    // The native decoder stops on nonpositive signed lengths. Allow only
                    // known ends at a packet boundary; never scan packet contents for a marker.
                    val padding = size - header - packets * 2 - bytes - 2
                    verifyPadding(input, payload, padding, length == WECHAT_END, current)
                    trim = length != STANDARD_END || padding > 0
                    if (trim && directory == null) throw Unavailable("SILK 输入尚未规范化")
                    break
                }
                if (length > MAX_PACKET_BYTES) throw Unavailable("SILK 分包长度不受支持")
                if (++packets > packetLimit) throw Unavailable("SILK 分包数量超出转换上限")
                try { input.readFully(payload, 0, length) }
                catch (_: EOFException) { throw Unavailable("SILK 分包内容不完整，请确认语音已下载完毕") }
                if (current != null && packets % 128L == 0L) check(current())
                if (timing != null) {
                    // A timing failure still falls back to the decoded track, never a partial clock.
                    val count = try { timing.packetFrames(payload, length) } catch (_: LinkageError) { 0 }
                    if (count in 1..MAX_FRAMES) frames += count else timing = null
                }
                bytes += length
                boundary?.invoke(packets, length + 2)
            }
            if (bytes == 0L) throw Unavailable("SILK 文件没有可用音频包")
            if (raw.channel.size() != size) throw Unavailable("语音文件已变化，请重新打开")
            val stats = SilkStats(packets, bytes, if (timing != null) frames else 0)
            if (directory == null || (!trim && marker != 3)) return SilkInput(source, stats)

            val body = if (trim) packets * 2 + bytes else size - header
            val file = copySilk(raw, directory, marker, header, body, checkNotNull(current))
            SilkInput(file, stats)
        }

        private fun verifyPadding(
            input: InputStream, buffer: ByteArray, length: Long, wechatEnd: Boolean, current: (() -> Boolean)?,
        ) {
            var mayRepeat = wechatEnd
            var left = length
            while (left > 0) {
                if (current != null) check(current())
                val count = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                if (count < 0) throw Unavailable("语音文件已变化，请重新打开")
                for (i in 0 until count) {
                    if (buffer[i] == 0.toByte()) continue
                    // Some received tails repeat 00 80 once among zeros. The preceding low byte
                    // was already checked, even if a short read split the word across buffers.
                    val offset = length - left + i
                    if (!mayRepeat || offset % 2L != 1L || buffer[i] != (WECHAT_END ushr 8).toByte())
                        throw Unavailable("SILK 结束标记后有无法识别的数据")
                    mayRepeat = false
                }
                left -= count
            }
        }

        private fun copySilk(raw: FileInputStream, directory: File, marker: Int, header: Int,
                             length: Long, active: () -> Boolean): File {
            // Rewind the same descriptor. Only the worker-owned copy is shortened;
            // 03 normalization and padded inputs share one file and one disk slot.
            val compatible = File(directory, "compatible.silk")
            check(!compatible.exists())
            var remaining = length
            raw.channel.position(header.toLong())
            compatible.outputStream().buffered().use { output ->
                if (marker != 0) output.write(2)
                output.write(SILK_MAGIC.toByteArray(Charsets.US_ASCII))
                val buffer = ByteArray(16 * 1024)
                while (remaining > 0) {
                    check(active())
                    val count = raw.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    if (count < 0) throw Unavailable("语音文件已变化，请重新打开")
                    output.write(buffer, 0, count)
                    remaining -= count
                }
            }
            return compatible
        }

        // Zero denotes the unprefixed container, not an accepted 00 prefix.
        private fun silkHeader(input: InputStream): Int? = when (val marker = input.read()) {
            2, 3 -> marker.takeIf { SILK_MAGIC.all { input.read() == it.code } }
            '#'.code -> 0.takeIf { SILK_MAGIC.drop(1).all { input.read() == it.code } }
            else -> null
        }
        // null: not a SILK stream; zero: recognizable framing but no usable first packet.
        @JvmStatic internal fun silkSampleRate(file: File): Int? = DataInputStream(file.inputStream().buffered()).use { input ->
            if (silkHeader(input) == null) return null
            val low = input.read()
            val high = input.read()
            if (low < 0 || high < 0) return 0
            val length = low or (high shl 8)
            if (length !in 4..MAX_PACKET_BYTES) return 0
            // Read and verify the whole declared first payload, but no further packets.
            val payload = ByteArray(length)
            try { input.readFully(payload) } catch (_: EOFException) { return 0 }
            var head = 0L
            repeat(4) {
                head = (head shl 8) or (payload[it].toLong() and 0xffL)
            }
            // SILK v3 SKP_Silk_range_dec_init and SKP_Silk_SamplingRates_CDF.
            // The first coded symbol uses initial range_Q16=65535, before normalization.
            when {
                head < 16_000L * 65_535 -> 8_000
                head < 32_000L * 65_535 -> 12_000
                head < 48_000L * 65_535 -> 16_000
                head < 65_535L * 65_535 -> 24_000
                else -> 0
            }
        }
    }
}