package com.nice.mm.runtime.host.voice

import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.ParcelFileDescriptor
import com.nice.mm.core.feature.VoicePreviewSettings
import com.nice.mm.runtime.host.HostEnvironment
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import me.yun.silk.SilkCodec

/** Worker-only preparation. One owner has at most two created audio files; source is read-only. */
internal class VoicePlaybackAudio(private val directory: File, private val codec: () -> SilkCodec) {
    data class Facts(val format: String, val duration: Int = 0, val sampleRate: Int = 0)
    class Unavailable(val note: String) : IOException(note)
    @Volatile private var work: File? = null

    fun prepare(source: File, current: () -> Boolean, facts: (Facts) -> Unit): ParcelFileDescriptor {
        HostEnvironment.requireWorker()
        check(current())
        val sourceRate = silkSampleRate(source)
        if (sourceRate == null) {
            // AMR and other platform-supported audio are not SILK and never need a copy or transcode.
            val original = inspect(source)
            facts(original)
            check(current())
            return open(source)
        }
        facts(Facts("SILK", sampleRate = sourceRate))
        val native = codec()
        check(current())
        work = directory
        if (directory.exists() && !directory.deleteRecursively()) throw Unavailable("语音临时文件清理失败")
        if (!directory.mkdirs()) throw Unavailable("语音临时目录不可用")
        val input = silkInput(source, directory, current)
        val duration = native.getDuration(input.path).toDuration()
        facts(Facts("SILK", duration, sourceRate))
        check(current())
        val mp3 = File(directory, "audio.mp3")
        if (silkFitsMp3(input, LIMIT) &&
            native.silkToMp3(input.path, mp3.path, SAMPLE_RATE) == 0 && validOutput(mp3)) {
            val output = try { inspect(mp3).takeIf { it.format == "MP3" } }
                catch (_: Unavailable) { null }
            if (output != null) {
                check(current())
                facts(Facts("SILK", output.duration.takeIf { it > 0 } ?: duration, sourceRate))
                if (input != source && !input.delete()) throw Unavailable("语音临时文件清理失败")
                return open(mp3)
            }
        }
        if (mp3.exists() && !mp3.delete()) throw Unavailable("语音临时文件清理失败")
        check(current())
        // Native duration counts packets as 20 ms, but a packet can carry five frames.
        // Bound the fallback by framing, even when native duration is unknown.
        if (!silkFitsPcm(input, LIMIT))
            throw Unavailable("SILK 解码失败或超出可试听大小")
        val pcm = File(directory, "audio.pcm")
        if (native.silkToPcm(input.path, pcm.path, SAMPLE_RATE) != 0)
            throw Unavailable("SILK 解码失败")
        val length = pcm.length()
        if (length !in 2..(LIMIT - WAV_HEADER_BYTES) || length % 2 != 0L)
            throw Unavailable("SILK 解码输出无效")
        facts(Facts("SILK", (length * 1000 / PCM_BYTES_PER_SECOND).toDuration(), sourceRate))
        // Retire the compatibility input before creating a second PCM-sized file.
        if (input != source && !input.delete()) throw Unavailable("语音临时文件清理失败")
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
        val current = work ?: return
        HostEnvironment.requireWorker()
        if (current.exists() && !current.deleteRecursively()) throw IOException("Voice player temporary cleanup failed")
        work = null
    }
    fun clean() = work == null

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
        private fun rawMp3(file: File): Boolean = file.inputStream().use { input ->
            val first = input.read()
            val second = input.read()
            val third = input.read()
            (first == 'I'.code && second == 'D'.code && third == '3'.code) ||
                (first == 0xff && second >= 0 && third >= 0 && (second and 0xe0) == 0xe0 &&
                    (second and 0x18) != 8 && (second and 6) == 2 && (third and 0xf0) != 0xf0 && (third and 12) != 12)
        }
        private const val MAX_PACKET_BYTES = 1024
        private const val SILK_MAGIC = "#!SILK_V3"
        // A v3 payload can contain up to five 20 ms frames. Our 24 kHz MP3 is MPEG-2
        // Layer III (at most 160 kb/s); reserve 64 KiB beyond frame data for encoder overhead.
        internal fun silkFitsMp3(file: File, maximum: Long) = silkFits(file, (maximum - 64 * 1024) / 2_000)
        internal fun validSilk(file: File) = silkFits(file, LIMIT / 2)
        private fun silkFitsPcm(file: File, maximum: Long) =
            silkFits(file, (maximum - WAV_HEADER_BYTES) / (PCM_BYTES_PER_SECOND / 10))
        private fun silkFits(file: File, packetLimit: Long): Boolean = DataInputStream(file.inputStream().buffered()).use { input ->
            if (!silkHeader(input)) return false
            val payload = ByteArray(MAX_PACKET_BYTES)
            var packets = 0L
            while (true) {
                val low = input.read()
                if (low < 0) break
                val high = input.read()
                if (high < 0) return false
                val length = low or (high shl 8)
                if (length == 0xffff) {
                    if (input.read() >= 0) return false
                    break
                }
                if (length > MAX_PACKET_BYTES || ++packets > packetLimit) return false
                try { input.readFully(payload, 0, length) } catch (_: EOFException) { return false }
            }
            packets > 0
        }
        private fun silkHeader(input: InputStream): Boolean = when (input.read()) {
            2, 3 -> SILK_MAGIC.all { input.read() == it.code }
            '#'.code -> SILK_MAGIC.drop(1).all { input.read() == it.code }
            else -> false
        }
        /** Adapt only the observed 03 container marker for the legacy JNI type/duration gate.
         * Its decoders seek past magic; packet lengths and payload stay byte-for-byte unchanged.
         * The caller owns directory cleanup and reserves input + output within its existing limit.
         */
        internal fun silkInput(source: File, directory: File, current: () -> Boolean): File {
            FileInputStream(source).buffered().use { input ->
                if (input.read() != 3) return source
                if (!SILK_MAGIC.all { input.read() == it.code }) return source
                check(current())
                val compatible = File(directory, "compatible.silk")
                compatible.outputStream().buffered().use { output ->
                    output.write(2)
                    output.write(SILK_MAGIC.toByteArray(Charsets.US_ASCII))
                    val buffer = ByteArray(16 * 1024)
                    var written = 1L + SILK_MAGIC.length
                    while (true) {
                        check(current())
                        val count = input.read(buffer)
                        if (count < 0) break
                        written += count
                        if (written > LIMIT) throw Unavailable("语音超出可试听大小")
                        output.write(buffer, 0, count)
                    }
                }
                return compatible
            }
        }
        // null: not a SILK stream; zero: recognizable framing but no usable first packet.
        @JvmStatic internal fun silkSampleRate(file: File): Int? = DataInputStream(file.inputStream().buffered()).use { input ->
            if (!silkHeader(input)) return null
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