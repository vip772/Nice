package com.nice.mm.runtime.host.forward

import com.nice.mm.runtime.config.VoiceBitrate
import android.app.Application
import android.os.ParcelFileDescriptor
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.VoiceHiFi
import com.nice.mm.core.feature.VoicePanelSettings
import com.nice.mm.core.feature.VoicePreviewSettings
import com.nice.mm.core.feature.VoicePlaybackTakeoverSettings
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.voice.VoiceHiFiDsp
import com.nice.mm.runtime.host.voice.VoicePanelSilk
import com.nice.mm.runtime.host.voice.VoicePreviewSource
import com.nice.mm.runtime.host.voice.VoicePlaybackAudio
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import me.yun.silk.AacCodec
import me.yun.silk.SilkCodec

/** pl's 24 kHz PCM -> Silk -> MP3 pipeline, with one owned work directory per generation. */
internal class VoiceTransferFiles(
    private val context: FeatureContext,
    private val application: Application,
    private val current: () -> Boolean,
) : AutoCloseable {
    data class Merged(val file: File, val duration: Int, val rates: String = "")
    // One worker, one begin()/close() scope. Never publish a previous track's reading.
    private var sourceBps = 0
    @Volatile private var work: File? = null
    @Volatile private var saved: File? = null
    @Volatile private var permit: AutoCloseable? = null
    @Volatile private var previewScratch: AutoCloseable? = null
    @Volatile private var previewDescriptor: ParcelFileDescriptor? = null
    @Volatile private var panelDecoder: AacCodec.OwnedMonoDecoder? = null
    private val panel = context.id() == VoicePanelSettings.ID
    private val playback = panel || context.id() == VoicePreviewSettings.ID || context.id() == VoicePlaybackTakeoverSettings.ID
    private val limit = if (playback) VoicePreviewSettings.MAX_AUDIO_BYTES else MAX_OUTPUT_BYTES

    private fun requireCurrent() {
        check(current() && !Thread.currentThread().isInterrupted) { "Voice operation ended" }
    }

    private fun begin(bytes: Long = if (playback) PLAYBACK_WORK_BYTES else MERGE_WORK_BYTES): File {
        HostEnvironment.requireWorker()
        close()
        requireCurrent()
        sourceBps = 0
        val lease = DISK.reserve(context.id(), bytes)
        permit = lease
        val directory = File(application.cacheDir, "Nice_voice_tools/${context.id()}")
        work = directory
        check(!directory.exists() || directory.deleteRecursively()) { "Voice stale files cleanup failed" }
        check(directory.mkdirs()) { "Voice work directory unavailable" }
        return directory
    }

    class PanelAudio(val descriptor: ParcelFileDescriptor, private val lease: AutoCloseable, val rates: String) : AutoCloseable {
        override fun close() {
            descriptor.close()
            lease.close()
        }
    }

    /** Unlink the temporary files on the worker. The player owns their charge until release. */
    fun preparePanelPreview(source: File): PanelAudio {
        check(panel && source.isFile && source.length() in 1..limit)
        val preview = VoicePlaybackAudio(File(begin(), "preview")) { SilkCodec.open() }
        var rates = ""
        val descriptor = preview.prepare(source, current, reserveScratch = { extra ->
            // MP3 or fallback PCM may temporarily need more than the output slot.
            check(previewScratch == null)
            previewScratch = DISK.reserve(context.id(), extra)
        }) { facts ->
            rates = if (facts.format == "SILK") {
                "${VoiceBitrate.silk(facts.silkBps)} · ${VoiceBitrate.text(facts.silkBps)}"
            } else {
                val bps = VoiceBitrate.average(source.length(), facts.duration.toLong())
                "${facts.format} · 文件均值 ${VoiceBitrate.text(bps)}"
            }
        }
        return handOff(descriptor, rates)
    }
    private fun handOff(descriptor: ParcelFileDescriptor, rates: String): PanelAudio {
        previewDescriptor = descriptor
        cleanupWork()
        requireCurrent()
        val audio = PanelAudio(descriptor, checkNotNull(permit), rates)
        previewDescriptor = null
        permit = null
        return audio
    }

    /** One source, one download/decoder, one player. A and B both come from the send-format SILK.
     * Only the comparison uses a short excerpt. The actual send always processes the entire clip. */
    fun comparePanel(local: File?, tone: VoiceHiFi, download: (File) -> Unit): PanelAudio {
        check(panel)
        val dir = begin(SONG_WORK_BYTES)
        val source = local ?: File(dir, "song.audio").also(download)
        checkOutput(source)
        val codec = SilkCodec.open()
        val pcm = File(dir, "voice.pcm")
        val input = panelSilk(source, dir, local == null)?.file
        val rate = if (input == null) decodePlayback(source, pcm, local == null, enhanced = true) else {
            sourceBps = VoicePanelSilk.decode(codec, input, pcm, SONG_WORK_BYTES, current)
            check(input.delete())
            SAMPLE_RATE
        }
        require(rate in 8_000..192_000)
        fun excerpt(file: File, hz: Int) {
            val bytes = 12L * hz * 2
            if (file.length() > bytes) RandomAccessFile(file, "rw").use { it.setLength(bytes) }
        }
        excerpt(pcm, rate)
        val pair = File(dir, "comparison.pcm")
        fun render(target: File, recipe: VoiceHiFi?): Int {
            // PCM excerpt <= 4.4 MiB, original side <= 576000 B. Leave both outside JNI's allowance.
            val silk = encodePlayback(pcm, codec, rate, limit, recipe, keepPcm = recipe == null)
            val bps = VoicePanelSilk.decode(codec, silk, target, PLAYBACK_WORK_BYTES, current, 602)
            check(silk.delete())
            excerpt(target, SAMPLE_RATE)
            return bps
        }
        val original = if (input == null) "普通 ${VoiceBitrate.text(render(pair, null))}" else {
            copy(pcm, pair)
            "原音直通"
        }
        val enhanced = File(dir, "enhanced.pcm")
        val enhancedBps = render(enhanced, tone)
        val sameLength = minOf(pair.length(), enhanced.length())
        RandomAccessFile(pair, "rw").use {
            it.setLength(sameLength)
            it.seek(sameLength)
            it.write(ByteArray(SAMPLE_RATE)) // 500 ms silence
        }
        RandomAccessFile(enhanced, "rw").use { it.setLength(sameLength) }
        append(enhanced, pair)
        val audio = VoicePlaybackAudio(dir) { codec }
        val rates = "音源均值 ${VoiceBitrate.text(sourceBps)}\n试听片段：$original → HiFi ${VoiceBitrate.text(enhancedBps)}"
        return handOff(audio.openWave(pair, current), rates)
    }
    /** One lease from the first downloaded byte through deletion of all conversion files. */
    fun preparePanelSong(tone: VoiceHiFi?, download: (File) -> Unit): Merged {
        check(panel)
        val directory = begin(SONG_WORK_BYTES)
        val source = File(directory, "song.audio")
        download(source)
        checkOutput(source)
        return preparePanel(source, directory, song = true, tone = tone)
    }

    /** Produces a real MP3; only a confirmed MP3 audio track follows the byte-copy path. */
    fun savePlayback(source: File, format: String): File {
        check(playback && source.length() in 1..limit)
        if (format == "MP3") return source // The verified original can feed the final export directly.
        val directory = begin()
        val output = File(directory, "voice.mp3")
        val codec = SilkCodec.open()
        val original = if (format == "SILK") source else normalizePlayback(source, directory, codec)
        val (input, stream) = VoicePlaybackAudio.silkInput(original, directory) { requireCurrent(); true }
        if (original != source && original != input) check(original.delete())
        requireCurrent()
        stream.reserveMp3Scratch { extra ->
            check(previewScratch == null)
            previewScratch = if (panel) DISK.reserve(context.id(), extra)
                else VoicePlaybackAudio.reserveChatOverflow(context.id(), extra, source, input)
        }
        requireCurrent()
        check(codec.silkToMp3(input.path, output.path, SAMPLE_RATE) == 0) { "Voice MP3 conversion failed" }
        checkOutput(output)
        if (input != source) check(input.delete()) { "Voice normalization cleanup failed" }
        return output
    }

    /** SILK and AMR-NB already fit the native voice contract; normalize other formats once. */
    fun forwardPlayback(source: File, format: String): File {
        check(playback && source.length() in 1..limit)
        if (format == "SILK" || format == "AMR-NB" && VoicePlaybackAudio.rawAmr(source)) return source
        return normalizePlayback(source, begin(), SilkCodec.open())
    }

    /** Stable private SILK input for the panel. Never give an externally mutable path to submitVoice. */
    fun preparePanel(source: File, tone: VoiceHiFi? = null): Merged {
        check(panel && source.isFile && source.length() in 1..limit)
        val directory = begin(if (tone == null) PLAYBACK_WORK_BYTES else SONG_WORK_BYTES)
        return preparePanel(source, directory, song = false, tone = tone)
    }
    private fun panelSilk(source: File, directory: File, song: Boolean): VoicePlaybackAudio.Companion.SilkInput? {
        val rate = VoicePlaybackAudio.silkSampleRate(source) ?: return null
        check(rate != 0) { "Invalid voice header" }
        // Validate the stable private bytes we send, never the externally mutable path.
        // A downloaded song already belongs to this operation. Neither uses the MP3 limit.
        val stable = if (song) source else File(directory, "original.silk").also { copy(source, it) }
        val prepared = VoicePlaybackAudio.silkInput(stable, directory, packetLimit = limit / 2) {
            requireCurrent(); true
        }
        if (prepared.file != stable) check(stable.delete())
        return prepared
    }
    private fun preparePanel(source: File, directory: File, song: Boolean, tone: VoiceHiFi?): Merged {
        val codec = SilkCodec.open()
        val prepared = panelSilk(source, directory, song)
        val input = prepared?.file
        val silk = when {
            input == null -> normalizePlayback(source, directory, codec, song, tone)
            tone == null -> input
            else -> {
                val pcm = File(directory, "voice.pcm")
                sourceBps = VoicePanelSilk.decode(codec, input, pcm, SONG_WORK_BYTES, current)
                check(input.delete())
                encodePlayback(pcm, codec, SAMPLE_RATE, SONG_WORK_BYTES - pcm.length(), tone)
            }
        }
        checkOutput(silk)
        val stream = if (prepared != null && tone == null) prepared.stats else
            checkNotNull(VoicePlaybackAudio.silkStats(silk, limit / 2)) { "Invalid voice stream" }
        val duration = codec.getDuration(silk.path)
        check(duration in 1..Int.MAX_VALUE.toLong()) { "Unknown voice duration" }
        // Both of our encoders write one 20 ms frame per packet. For a pass-through
        // file this is not guaranteed: measure that during playback, never guess here.
        val rates = if (tone == null && input != null) "SILK 原音直通" else {
            val output = VoiceBitrate.average(stream.payload, stream.packets * 20)
            "音源 ${VoiceBitrate.text(sourceBps)} → ${VoiceBitrate.silk(output)} ${VoiceBitrate.text(output)}"
        }
        return Merged(silk, duration.toInt(), rates)
    }

    /** Publish in the chosen folder without ever treating user files as disposable cache. */
    fun collectPanel(clip: Merged, directory: File, unchanged: () -> Boolean) {
        HostEnvironment.requireWorker()
        check(panel && permit != null && clip.file.parentFile == work)
        requireCurrent()
        val staging = File.createTempFile(".Nice_voice_${exportTime()}_", ".part", directory)
        saved = staging
        copy(clip.file, staging)
        checkOutput(staging)
        check(staging.length() == clip.file.length() && unchanged())
        val target = File(directory, staging.name.removePrefix(".").removeSuffix(".part") + ".silk")
        requireCurrent()
        Files.move(staging.toPath(), target.toPath())
        saved = null
    }

    private fun normalizePlayback(source: File, directory: File, codec: SilkCodec, song: Boolean = false,
                                  tone: VoiceHiFi? = null): File {
        val pcm = File(directory, "voice.pcm")
        val rate = decodePlayback(source, pcm, song, tone != null)
        val remaining = if (song || tone != null) SONG_WORK_BYTES - pcm.length() else limit
        return encodePlayback(pcm, codec, rate, remaining, tone)
    }
    private fun decodePlayback(source: File, pcm: File, song: Boolean, enhanced: Boolean): Int {
        val pcmLimit = if (song || enhanced) SONG_PCM_BYTES else limit
        val decoded = if (panel) {
            val decoder = AacCodec.OwnedMonoDecoder()
            panelDecoder = decoder
            try {
                val result = decoder.decode(source.path, pcm.path, pcmLimit) { current() }
                if (result.code == 0 && result.sampleRate > 0) {
                    val ms = pcm.length() * 1000 / (result.sampleRate * 2L)
                    sourceBps = VoiceBitrate.average(decoder.audioBytes, ms)
                }
                result
            } finally { releaseDecoder() }
        } else AacCodec.decodeVoiceToMonoPcm(source.path, pcm.path, limit)
        check(decoded.code == 0 && decoded.sampleRate > 0 && pcm.length() % 2L == 0L) { "Voice PCM decoding failed" }
        requireCurrent()
        check(pcm.isFile && pcm.length() in 1..pcmLimit) { "Voice PCM capacity" }
        // Only the private song belongs to this operation. User media is always read-only.
        if (song) check(source.delete()) { "Song input cleanup failed" }
        return decoded.sampleRate
    }
    private fun encodePlayback(pcm: File, codec: SilkCodec, rate: Int, remaining: Long, tone: VoiceHiFi?,
                               keepPcm: Boolean = false): File {
        val duration = pcm.length() * 1000 / (rate * 2L)
        // The native encoder emits one <=1024-byte payload per 20 ms, plus length/framing bytes.
        check((duration / 20 + 2) * 1026 + 12 <= remaining) { "Voice normalization capacity" }
        if (tone != null) VoiceHiFiDsp(rate, tone).process(pcm, current)
        val silk = File(pcm.parentFile, "normalized.silk")
        requireCurrent()
        val result = if (panel && tone != null) {
            codec.pcmToPanelSilk(pcm.path, silk.path, rate, minOf(limit, remaining).toInt()) {
                current() && !Thread.currentThread().isInterrupted
            }
        } else codec.pcmToSilk(pcm.path, silk.path, SAMPLE_RATE, rate, 1)
        check(result == 0) { "Voice normalization failed" }
        requireCurrent()
        checkOutput(silk)
        val encoded = codec.getDuration(silk.path)
        check(encoded > 0 && encoded >= duration - 20L) { "Voice normalization truncated" }
        if (!keepPcm) check(pcm.delete()) { "Voice PCM cleanup failed" }
        return silk
    }

    fun merge(sources: List<VoicePreviewSource.Source>, saveOutput: Boolean): Merged {
        require(sources.size in 2..MAX_MESSAGES)
        val directory = begin()
        val codec = SilkCodec.open()
        val pcm = File(directory, "merged.pcm")
        for (source in sources) {
            requireCurrent()
            val part = File(directory, "part.pcm")
            val normalized = File(directory, "part.silk")
            val fileType = codec.getFileType(source.file.path)
            val input = if (fileType == 1) source.file else {
                check(AacCodec.autoToSilkCompat(source.file.path, normalized.path, codec, SAMPLE_RATE) == 0) {
                    "Voice normalization failed"
                }
                checkOutput(normalized)
                normalized
            }
            requireCurrent()
            val duration = codec.getDuration(input.path)
            check(duration <= MAX_PCM_BYTES * 1000 / (SAMPLE_RATE * 2) &&
                (duration <= 0 || pcm.length() + duration * SAMPLE_RATE * 2 / 1000 <= MAX_PCM_BYTES)) { "Voice PCM capacity" }
            check(codec.silkToPcm(input.path, part.path, SAMPLE_RATE) == 0 && part.isFile && part.length() > 0) {
                "Voice PCM decoding failed"
            }
            check(pcm.length() + part.length() <= MAX_PCM_BYTES) { "Voice PCM capacity" }
            append(part, pcm)
            check(part.delete()) { "Voice part cleanup failed" }
            check(!normalized.exists() || normalized.delete()) { "Voice normalization cleanup failed" }
        }
        requireCurrent()
        val silk = File(directory, "merged.silk")
        check(codec.pcmToSilk(pcm.path, silk.path, SAMPLE_RATE, SAMPLE_RATE, 1) == 0) { "Voice Silk encoding failed" }
        checkOutput(silk)
        val detected = codec.getDuration(silk.path)
        val fallback = sources.sumOf { it.duration.toLong().coerceAtLeast(1) }
        val duration = (if (detected > 0) detected else fallback).coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
        if (!saveOutput) return Merged(silk, duration)
        requireCurrent()
        val output = File(directory, "merged.mp3")
        check(codec.silkToMp3(silk.path, output.path, SAMPLE_RATE) == 0) { "Merged voice MP3 conversion failed" }
        checkOutput(output)
        return Merged(output, duration)
    }

    /** The owner must acknowledge a complete export or close will remove it. */
    fun exportMerged(source: File): File {
        HostEnvironment.requireWorker()
        requireCurrent()
        val directory = mediaDirectory()
        val time = exportTime()
        val target = File(directory, "Nice_merged_voice_$time.mp3").also {
            check(it.createNewFile()) { "Voice output already exists" }
        }
        saved = target
        copy(source, target)
        checkOutput(target)
        requireCurrent()
        return target
    }

    /** Until the atomic rename commits, cancellation/failure still owns a removable .part file. */
    fun exportPlayback(source: File, stillSame: () -> Boolean): File {
        HostEnvironment.requireWorker()
        check(playback)
        if (permit == null) begin()
        val directory = mediaDirectory()
        val staging = File.createTempFile(".Nice_voice_${exportTime()}_", ".part", directory)
        saved = staging
        copy(source, staging)
        checkOutput(staging)
        check(stillSame()) { "Voice source changed during export" }
        requireCurrent()
        val target = File(directory, staging.name.removePrefix(".").removeSuffix(".part") + ".mp3")
        Files.move(staging.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        saved = null
        return target
    }

    private fun mediaDirectory(): File {
        val media = application.externalMediaDirs?.firstOrNull { it != null }
            ?: File("/storage/emulated/0/Android/media/${application.packageName}")
        val directory = File(media, "Nice/Voice")
        check(directory.isDirectory || directory.mkdirs() || directory.isDirectory) { "Voice save directory unavailable" }
        return directory
    }
    private fun exportTime() = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())

    fun acknowledge(target: File) {
        if (saved === target) saved = null
    }

    private fun checkOutput(file: File) {
        requireCurrent()
        check(file.isFile && file.length() in 1..limit) { "Voice output capacity" }
    }

    private fun append(source: File, target: File) = transfer(source, target, true)
    private fun copy(source: File, target: File) = transfer(source, target, false)
    private fun transfer(source: File, target: File, append: Boolean) {
        FileInputStream(source).use { input ->
            FileOutputStream(target, append).use { output ->
                val buffer = ByteArray(16 * 1024)
                var written = 0L
                while (true) {
                    requireCurrent()
                    val count = input.read(buffer)
                    if (count < 0) break
                    written += count
                    check(!playback || written <= limit) { "Voice copy capacity" }
                    output.write(buffer, 0, count)
                }
            }
        }
    }

    fun cleanupWork() {
        HostEnvironment.requireWorker()
        try {
            saved?.let { check(!it.exists() || it.delete()) { "Voice uncommitted output cleanup failed" }; saved = null }
        } finally {
            work?.let { check(!it.exists() || it.deleteRecursively()) { "Voice work cleanup failed" }; work = null }
            previewScratch?.close()
            previewScratch = null
        }
    }

    fun releaseCleanPermit() {
        if (work == null && saved == null && previewScratch == null && previewDescriptor == null && panelDecoder == null) {
            permit?.close()
            permit = null
        }
    }

    private fun releaseDecoder() {
        panelDecoder?.close()
        panelDecoder = null
    }
    override fun close() {
        try {
            previewDescriptor?.close()
            previewDescriptor = null
        } finally {
            try { releaseDecoder() } finally { cleanupWork() }
        }
        releaseCleanPermit()
    }
    fun clean() = work == null && saved == null && permit == null && previewScratch == null &&
        panelDecoder == null && previewDescriptor == null

    companion object {
        const val MAX_MESSAGES = 256
        const val MAX_OUTPUT_BYTES = 256L * 1024 * 1024
        private const val SAMPLE_RATE = 24_000
        // 256 native one-minute voice messages, mono PCM16; data stays on disk.
        private const val MAX_PCM_BYTES = MAX_MESSAGES * 60_000L * SAMPLE_RATE * 2 / 1000
        private const val MERGE_WORK_BYTES = 2L * 1024 * 1024 * 1024
        // PCM+SILK, SILK+MP3, or MP3+external staging; source is read-only.
        private const val PLAYBACK_WORK_BYTES = 2 * VoicePreviewSettings.MAX_AUDIO_BYTES
        // OwnedMonoDecoder caps mono PCM at 64 MiB. Retire the download before writing SILK.
        private const val SONG_PCM_BYTES = 64L * 1024 * 1024
        private const val SONG_WORK_BYTES = SONG_PCM_BYTES + VoicePreviewSettings.MAX_AUDIO_BYTES
        private val DISK = ResourceBudget(mapOf(
            "multi_voice_merge" to MERGE_WORK_BYTES, VoicePreviewSettings.ID to PLAYBACK_WORK_BYTES,
            VoicePlaybackTakeoverSettings.ID to PLAYBACK_WORK_BYTES, VoicePanelSettings.ID to SONG_WORK_BYTES))
    }
}
