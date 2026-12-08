package com.nice.mm.runtime.host.voice

import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.ParcelFileDescriptor
import com.nice.mm.core.feature.VoicePreviewSettings
import com.nice.mm.runtime.host.HostEnvironment
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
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
        if (!isSilk(source)) {
            // AMR and other platform-supported audio are not SILK and never need a copy or transcode.
            val original = inspect(source)
            facts(original)
            check(current())
            return open(source)
        }
        facts(Facts("SILK"))
        val native = codec()
        val duration = native.getDuration(source.path).toDuration()
        facts(Facts("SILK", duration))
        check(current())
        work = directory
        if (directory.exists() && !directory.deleteRecursively()) throw Unavailable("语音临时文件清理失败")
        if (!directory.mkdirs()) throw Unavailable("语音临时目录不可用")
        val mp3 = File(directory, "audio.mp3")
        if (native.silkToMp3(source.path, mp3.path, SAMPLE_RATE) == 0 && validOutput(mp3)) {
            val output = try { inspect(mp3).takeIf { it.format == "MP3" } }
                catch (_: Unavailable) { null }
            if (output != null) {
                check(current())
                return open(mp3)
            }
        }
        if (mp3.exists() && !mp3.delete()) throw Unavailable("语音临时文件清理失败")
        check(current())
        // Preserve the original compressed route for long clips. Only use the PCM fallback
        // when the native duration bounds a mono PCM16 WAV within the existing output limit.
        if (duration <= 0 || duration.toLong() * PCM_BYTES_PER_SECOND / 1000 > LIMIT - WAV_HEADER_BYTES)
            throw Unavailable("SILK 解码失败或超出可试听大小")
        val pcm = File(directory, "audio.pcm")
        if (native.silkToPcm(source.path, pcm.path, SAMPLE_RATE) != 0)
            throw Unavailable("SILK 解码失败")
        val length = pcm.length()
        if (length !in 2..(LIMIT - WAV_HEADER_BYTES) || length % 2 != 0L)
            throw Unavailable("SILK 解码输出无效")
        facts(Facts("SILK", (length * 1000 / PCM_BYTES_PER_SECOND).toDuration()))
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
                    "audio/mpeg" -> "MP3"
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
        private fun isSilk(file: File) = file.inputStream().use { input ->
            val first = input.read()
            val marker = "#!SILK_V3"
            if (first == 2) marker.all { input.read() == it.code }
            else first == '#'.code && marker.drop(1).all { input.read() == it.code }
        }
    }
}