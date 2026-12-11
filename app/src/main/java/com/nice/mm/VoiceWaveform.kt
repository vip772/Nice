package com.nice.mm

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import java.io.File
import java.nio.ByteBuffer

import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max

/** Builds a bounded amplitude envelope; the preview owner controls descriptor lifetime. */
internal object VoiceWaveform {
    const val BIN_COUNT = 64
    private const val MAX_AUDIO_BYTES = 10L * 1024 * 1024
    private const val MAX_DURATION_MS = 10 * 60 * 1000L
    private const val MAX_DECODE_MS = 20_000L
    private const val DEQUEUE_TIMEOUT_US = 10_000L

    fun openIndependentSource(descriptor: ParcelFileDescriptor): ParcelFileDescriptor? = try {
        ParcelFileDescriptor.open(File("/proc/self/fd/${descriptor.fd}"), ParcelFileDescriptor.MODE_READ_ONLY)
    } catch (_: Exception) { null }

    fun decode(
        descriptor: ParcelFileDescriptor,
        durationHintMs: Int,
        active: () -> Boolean,
    ): FloatArray? {
        val size = descriptor.statSize
        if (size !in 1..MAX_AUDIO_BYTES) return null
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(descriptor.fileDescriptor, 0, size)
            val track = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            val inputFormat = extractor.getTrackFormat(track)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: return null
            val trackDurationUs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION))
                inputFormat.getLong(MediaFormat.KEY_DURATION) else 0L
            val durationUs = trackDurationUs.takeIf { it > 0 }
                ?: durationHintMs.takeIf { it > 0 }?.times(1000L)
                ?: 0L
            if (durationUs <= 0 || durationUs > MAX_DURATION_MS * 1000L) return null
            val peaks = FloatArray(BIN_COUNT)
            extractor.selectTrack(track)
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()
            var inputEnded = false
            var outputEnded = false
            var sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var encoding = AudioFormat.ENCODING_PCM_16BIT
            val startedAt = SystemClock.elapsedRealtime()

            while (!outputEnded) {
                if (!active() || SystemClock.elapsedRealtime() - startedAt > MAX_DECODE_MS) return null
                if (!inputEnded) {
                    val inputIndex = decoder.dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val input = decoder.getInputBuffer(inputIndex) ?: return null
                        input.clear()
                        val sampleSize = extractor.readSampleData(input, 0)
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(inputIndex, 0, 0, 0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEnded = true
                        } else {
                            decoder.queueInputBuffer(inputIndex, 0, sampleSize,
                                extractor.sampleTime.coerceAtLeast(0), 0)
                            extractor.advance()
                        }
                    }
                }

                when (val outputIndex = decoder.dequeueOutputBuffer(info, DEQUEUE_TIMEOUT_US)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outputFormat = decoder.outputFormat
                        if (outputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE))
                            sampleRate = outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        if (outputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT))
                            channels = outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        if (outputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING))
                            encoding = outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    }
                    MediaCodec.INFO_TRY_AGAIN_LATER, MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                    else -> if (outputIndex >= 0) {
                        try {
                            val output = decoder.getOutputBuffer(outputIndex)
                            if (output != null && info.size > 0) {
                                output.position(info.offset)
                                output.limit(info.offset + info.size)
                                accumulate(output.slice().order(ByteOrder.LITTLE_ENDIAN), info.presentationTimeUs,
                                    sampleRate, channels, encoding, durationUs, peaks)
                            }
                            outputEnded = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        } finally {
                            decoder.releaseOutputBuffer(outputIndex, false)
                        }
                    }
                }
            }
            if (!active() || peaks.none { it > 0f }) return null
            val maximum = peaks.maxOrNull() ?: return null
            if (maximum <= 0f) return null
            return FloatArray(peaks.size) { index -> (peaks[index] / maximum).coerceIn(0f, 1f) }
        } catch (_: Exception) {
            return null
        } finally {
            try { decoder?.stop() } catch (_: Exception) { }
            try { decoder?.release() } catch (_: Exception) { }
            try { extractor.release() } catch (_: Exception) { }
        }
    }

    private fun accumulate(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        sampleRate: Int,
        channels: Int,
        encoding: Int,
        durationUs: Long,
        peaks: FloatArray,
    ) {
        if (sampleRate <= 0 || channels <= 0) return
        val bytesPerSample = when (encoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 1
            AudioFormat.ENCODING_PCM_FLOAT -> 4
            AudioFormat.ENCODING_PCM_16BIT -> 2
            else -> return
        }
        val frameBytes = channels * bytesPerSample
        val frames = buffer.remaining() / frameBytes
        for (frame in 0 until frames) {
            var amplitude = 0f
            repeat(channels) {
                val value = when (encoding) {
                    AudioFormat.ENCODING_PCM_8BIT -> abs((buffer.get().toInt() and 0xff) - 128) / 128f
                    AudioFormat.ENCODING_PCM_FLOAT -> abs(buffer.float).coerceIn(0f, 1f)
                    else -> abs(buffer.short.toInt()) / 32768f
                }
                amplitude = max(amplitude, value)
            }
            val frameTimeUs = presentationTimeUs + frame * 1_000_000L / sampleRate
            if (frameTimeUs in 0 until durationUs) {
                val index = (frameTimeUs * BIN_COUNT / durationUs).toInt().coerceIn(0, BIN_COUNT - 1)
                peaks[index] = max(peaks[index], amplitude)
            }
        }
    }
}
