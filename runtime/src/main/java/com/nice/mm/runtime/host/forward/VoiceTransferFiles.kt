package com.nice.mm.runtime.host.forward

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.voice.VoicePreviewSource
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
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
    data class Merged(val file: File, val duration: Int)
    @Volatile private var work: File? = null
    @Volatile private var saved: File? = null
    private var permit: AutoCloseable? = null

    private fun requireCurrent() {
        check(current() && !Thread.currentThread().isInterrupted) { "Voice operation ended" }
    }

    private fun begin(): File {
        HostEnvironment.requireWorker()
        close()
        requireCurrent()
        val lease = DISK.reserve(context.id(), if (context.id() == "chat_voice_save") SAVE_WORK_BYTES else MERGE_WORK_BYTES)
        permit = lease
        val directory = File(application.cacheDir, "Nice_voice_tools/${context.id()}")
        work = directory
        check(!directory.exists() || directory.deleteRecursively()) { "Voice stale files cleanup failed" }
        check(directory.mkdirs()) { "Voice work directory unavailable" }
        return directory
    }

    fun save(source: VoicePreviewSource.Source): File {
        val directory = begin()
        val output = File(directory, "voice.mp3")
        val codec = codec(context.moduleApkPath())
        requireCurrent()
        if (source.file.extension.equals("mp3", true) || codec.getFileType(source.file.path) == 2) {
            copy(source.file, output)
        } else {
            check(codec.silkToMp3(source.file.path, output.path, SAMPLE_RATE) == 0) { "Voice MP3 conversion failed" }
        }
        checkOutput(output)
        return output
    }

    fun merge(sources: List<VoicePreviewSource.Source>, saveOutput: Boolean): Merged {
        require(sources.size in 2..MAX_MESSAGES)
        val directory = begin()
        val codec = codec(context.moduleApkPath())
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

    /** Permanent output is committed only after the matching UI acknowledgement. */
    fun export(source: File, merged: Boolean): File {
        HostEnvironment.requireWorker()
        requireCurrent()
        val media = application.externalMediaDirs?.firstOrNull { it != null }
            ?: File("/storage/emulated/0/Android/media/${application.packageName}")
        val directory = File(media, "Nice/Voice")
        check(directory.isDirectory || directory.mkdirs()) { "Voice save directory unavailable" }
        val time = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val target = File(directory, if (merged) "Nice_merged_voice_$time.mp3" else "Nice_voice_$time.mp3")
        check(target.createNewFile()) { "Voice output already exists" }
        saved = target
        copy(source, target)
        checkOutput(target)
        requireCurrent()
        return target
    }

    fun acknowledge(target: File) {
        if (saved === target) saved = null
    }

    private fun checkOutput(file: File) {
        requireCurrent()
        check(file.isFile && file.length() in 1..MAX_OUTPUT_BYTES) { "Voice output capacity" }
    }

    private fun append(source: File, target: File) = transfer(source, target, true)
    private fun copy(source: File, target: File) = transfer(source, target, false)
    private fun transfer(source: File, target: File, append: Boolean) {
        FileInputStream(source).use { input ->
            FileOutputStream(target, append).use { output ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    requireCurrent()
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                }
            }
        }
    }

    override fun close() {
        HostEnvironment.requireWorker()
        saved?.let { check(!it.exists() || it.delete()) { "Voice uncommitted output cleanup failed" }; saved = null }
        work?.let { check(!it.exists() || it.deleteRecursively()) { "Voice work cleanup failed" }; work = null }
        permit?.close()
        permit = null
    }
    fun clean() = work == null && saved == null && permit == null

    companion object {
        const val MAX_MESSAGES = 256
        const val MAX_OUTPUT_BYTES = 256L * 1024 * 1024
        private const val SAMPLE_RATE = 24_000
        // 256 native one-minute voice messages, mono PCM16; data stays on disk.
        private const val MAX_PCM_BYTES = MAX_MESSAGES * 60_000L * SAMPLE_RATE * 2 / 1000
        private const val SAVE_WORK_BYTES = 2 * MAX_OUTPUT_BYTES
        private const val MERGE_WORK_BYTES = 2L * 1024 * 1024 * 1024
        private val DISK = ResourceBudget(mapOf("chat_voice_save" to SAVE_WORK_BYTES,
            "multi_voice_merge" to MERGE_WORK_BYTES))
        @Volatile private var loaded = false
        private fun codec(moduleApk: String): SilkCodec {
            if (!loaded) synchronized(VoiceTransferFiles::class.java) {
                if (!loaded) {
                    val abi = if (android.os.Process.is64Bit()) "arm64-v8a" else "armeabi-v7a"
                    System.load("$moduleApk!/lib/$abi/libsilk_codec.so")
                    loaded = true
                }
            }
            return SilkCodec()
        }
    }
}
