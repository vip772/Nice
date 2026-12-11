package com.nice.mm

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Handler
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

/** Bounded, window-owned analysis of the same audio used by the preview player. */
internal object VoiceWaveform {
    private const val MAX_AUDIO_BYTES = 10L * 1024 * 1024
    private const val BIN_US = 50_000L
    private const val MAX_BINS = 12_000
    private const val MAX_DECODE_MS = 20_000L
    private const val DEQUEUE_TIMEOUT_US = 10_000L

    // A canceled native read keeps the worker until actual exit; rapid reopen can queue one replacement.
    private val workers = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, ArrayBlockingQueue(1),
        { task -> Thread(task, "Nice-voice-waveform") }, ThreadPoolExecutor.AbortPolicy()).apply {
        allowCoreThreadTimeOut(true)
    }

    fun request(
        audio: ParcelFileDescriptor, durationHintMs: Int, main: Handler, onResult: (Request, FloatArray?) -> Unit,
    ): Request? {
        val descriptor = try { ParcelFileDescriptor.dup(audio.fileDescriptor) }
        catch (_: IOException) { return null }
        val request = Request(descriptor, durationHintMs, main, onResult)
        return try { workers.execute(request); request }
        catch (_: RejectedExecutionException) { request.close(); null }
    }

    class Request internal constructor(
        descriptor: ParcelFileDescriptor,
        private val durationHintMs: Int,
        private val main: Handler,
        onResult: (Request, FloatArray?) -> Unit,
    ) : Runnable, AutoCloseable {
        private val pending = AtomicReference<ParcelFileDescriptor?>(descriptor)
        private val completion = AtomicReference<((Request, FloatArray?) -> Unit)?>(onResult)

        override fun run() {
            val descriptor = pending.getAndSet(null) ?: return
            // Only the worker closes a claimed fd, after the extractor has released it.
            val peaks = try { descriptor.use { decode(it, durationHintMs) { completion.get() != null } } }
            catch (_: Exception) { null }
            if (completion.get() != null && !main.postAtTime({
                    completion.getAndSet(null)?.invoke(this, peaks)
                }, this, SystemClock.uptimeMillis())) close()
            // If close raced with postAtTime, also remove the just-posted callback.
            if (completion.get() == null) main.removeCallbacksAndMessages(this)
        }

        override fun close() {
            completion.set(null)
            workers.remove(this)
            main.removeCallbacksAndMessages(this)
            runCatching { pending.getAndSet(null)?.close() }
        }
    }

    /** The granted fd remains readable after unlink or across UIDs. pread never moves the player's offset. */
    private class FdDataSource(
        private val source: ParcelFileDescriptor,
        private val length: Long,
    ) : MediaDataSource() {
        override fun getSize() = length

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (size == 0) return 0
            if (position >= length) return -1
            val count = minOf(size.toLong(), length - position).toInt()
            return try {
                Os.pread(source.fileDescriptor, buffer, offset, count, position).takeIf { it > 0 } ?: -1
            } catch (error: ErrnoException) { throw IOException(error) }
        }

        override fun close() = Unit // The decoder worker owns the descriptor, not the callback.
    }

    private fun decode(descriptor: ParcelFileDescriptor, durationHintMs: Int, active: () -> Boolean): FloatArray? {
        val size = descriptor.statSize
        if (!active() || size !in 1..MAX_AUDIO_BYTES) return null
        val startedAt = SystemClock.elapsedRealtime()
        val running = { active() && SystemClock.elapsedRealtime() - startedAt < MAX_DECODE_MS }
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(FdDataSource(descriptor, size))
            val track = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val trackDurationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            val durationUs = trackDurationUs.takeIf { it > 0 } ?: durationHintMs.toLong() * 1000L
            if (durationUs !in 1..Int.MAX_VALUE * 1000L || !running()) return null
            val peaks = FloatArray(((durationUs - 1) / BIN_US + 1).coerceAtMost(MAX_BINS.toLong()).toInt())
            extractor.selectTrack(track)
            val decoded = if (mime == "audio/raw") {
                readPcm(extractor, format, durationUs, peaks, running)
            } else {
                decodeTrack(extractor, format, mime, durationUs, peaks, running)
            }
            if (!decoded || !running()) return null
            val maximum = peaks.maxOrNull() ?: 0f
            if (maximum > 0f) for (index in peaks.indices) peaks[index] /= maximum
            return peaks // A silent track has a real, all-zero envelope; it isn't an analysis failure.
        } finally {
            extractor.release()
        }
    }

    private fun readPcm(
        extractor: MediaExtractor, format: MediaFormat, durationUs: Long, peaks: FloatArray, running: () -> Boolean,
    ): Boolean {
        val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val encoding = format.pcmEncoding()
        // MediaExtractor yields raw PCM access units; WAV needs no second platform decoder.
        val buffer = ByteBuffer.allocateDirect(64 * 1024).order(ByteOrder.LITTLE_ENDIAN)
        var decoded = false
        while (running()) {
            buffer.clear()
            val bytes = extractor.readSampleData(buffer, 0)
            if (bytes < 0) return decoded
            buffer.position(0).limit(bytes)
            if (accumulate(buffer, extractor.sampleTime, rate, channels, encoding, durationUs, peaks)) decoded = true
            if (!extractor.advance()) return decoded
        }
        return false
    }

    private fun decodeTrack(
        extractor: MediaExtractor, format: MediaFormat, mime: String, durationUs: Long,
        peaks: FloatArray, running: () -> Boolean,
    ): Boolean {
        val decoder = MediaCodec.createDecoderByType(mime)
        try {
            decoder.configure(format, null, null, 0)
            decoder.start()
            val info = MediaCodec.BufferInfo()
            var inputEnded = false
            var decoded = false
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var encoding = AudioFormat.ENCODING_PCM_16BIT
            while (running()) {
                if (!inputEnded) {
                    val index = decoder.dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
                    if (index >= 0) {
                        val input = decoder.getInputBuffer(index) ?: return false
                        input.clear()
                        val bytes = extractor.readSampleData(input, 0)
                        if (bytes < 0) {
                            decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEnded = true
                        } else {
                            decoder.queueInputBuffer(index, 0, bytes, extractor.sampleTime.coerceAtLeast(0), 0)
                            extractor.advance()
                        }
                    }
                }
                val index = decoder.dequeueOutputBuffer(info, DEQUEUE_TIMEOUT_US)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val output = decoder.outputFormat
                    if (output.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = output.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (output.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    encoding = output.pcmEncoding()
                } else if (index >= 0) {
                    try {
                        val output = decoder.getOutputBuffer(index)
                        if (output != null && info.size > 0) {
                            output.position(info.offset).limit(info.offset + info.size)
                            if (accumulate(output.order(ByteOrder.LITTLE_ENDIAN), info.presentationTimeUs, rate, channels,
                                    encoding, durationUs, peaks)) decoded = true
                        }
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return decoded
                    } finally { decoder.releaseOutputBuffer(index, false) }
                }
            }
            return false
        } finally {
            runCatching { decoder.stop() }
            decoder.release()
        }
    }

    private fun MediaFormat.pcmEncoding() = if (containsKey(MediaFormat.KEY_PCM_ENCODING))
        getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT

    private fun accumulate(
        buffer: ByteBuffer, startUs: Long, rate: Int, channels: Int, encoding: Int, durationUs: Long, peaks: FloatArray,
    ): Boolean {
        if (rate <= 0 || channels <= 0) return false
        val sampleBytes = when (encoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 1
            AudioFormat.ENCODING_PCM_16BIT -> 2
            AudioFormat.ENCODING_PCM_FLOAT -> 4
            else -> return false
        }
        val frames = buffer.remaining() / (channels * sampleBytes)
        for (frame in 0 until frames) {
            var amplitude = 0f
            repeat(channels) {
                val value = when (encoding) {
                    AudioFormat.ENCODING_PCM_8BIT -> abs((buffer.get().toInt() and 0xff) - 128) / 128f
                    AudioFormat.ENCODING_PCM_FLOAT -> abs(buffer.float).coerceAtMost(1f)
                    else -> abs(buffer.short.toInt()) / 32768f
                }
                if (value > amplitude) amplitude = value
            }
            val time = startUs + frame * 1_000_000L / rate
            if (time in 0 until durationUs) {
                val index = (time * peaks.size / durationUs).toInt()
                if (amplitude > peaks[index]) peaks[index] = amplitude
            }
        }
        return frames > 0
    }
}
