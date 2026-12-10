package com.nice.mm.runtime.plugin;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.os.Looper;
import android.os.SystemClock;
import com.nice.mm.core.feature.ScriptPluginSettings;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import me.yun.silk.AacCodec;

/** One worker-owned decode/encode slot. An encoder may start only after its decoder releases. */
final class PlAacEncoder implements DeferredCleanup {
    private static final int TIMEOUT_US = 10000, HEADER_BYTES = 7, MAX_FRAME_BYTES = 8191;
    private static final int M4A_HEADER_RESERVE = 128 * 1024, M4A_TABLE_BYTES_PER_SAMPLE = 64;
    private static final int[] RATES = {96000, 88200, 64000, 48000, 44100, 32000, 24000,
            22050, 16000, 12000, 11025, 8000, 7350};
    private volatile boolean inUse = true;
    private volatile AacCodec.OwnedMonoDecoder decoder;
    private volatile Path scratch;
    private volatile MediaCodec codec;
    private volatile MediaMuxer muxer;
    private volatile Path failedStage;
    private final AtomicBoolean releasing = new AtomicBoolean();

    static int minimumOutputBytes(boolean m4a) {
        return 1 + (m4a ? M4A_HEADER_RESERVE + M4A_TABLE_BYTES_PER_SAMPLE : HEADER_BYTES);
    }

    boolean inUse() { return inUse; }
    void ownScratch(Path path) { scratch = path; }

    AacCodec.PcmDecodeResult decode(Path input, Path output, long limit, BooleanSupplier active) throws IOException {
        decoder = new AacCodec.OwnedMonoDecoder();
        var result = decoder.decode(input.toString(), output.toString(), limit, active);
        releaseDecoder();
        return result;
    }

    private void releaseDecoder() throws IOException {
        var held = decoder;
        if (held != null) {
            held.close();
            decoder = null;
        }
    }

    void encode(Path input, Path output, int sampleRate, int channels, long limit, boolean m4a,
                BooleanSupplier active) throws IOException {
        if (decoder != null) throw new IOException("PL decode lease still held");
        int frequency = frequencyIndex(sampleRate);
        boolean validChannels = m4a ? channels >= 1 && channels <= 8 : channels >= 1 && channels <= 6 || channels == 8;
        if (frequency < 0 || !validChannels || limit <= (m4a ? M4A_HEADER_RESERVE : HEADER_BYTES))
            throw new IOException("PL AAC parameters or output capacity");
        int frameBytes = channels * 2; // raw little-endian 16-bit interleaved PCM
        try (FileChannel pcm = FileChannel.open(input, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            long total = pcm.size();
            if (total == 0 || total > PluginFiles.MAX_FILE_BYTES || total % frameBytes != 0)
                throw new IOException("PL PCM input size");
            long start = SystemClock.elapsedRealtime();
            checkActive(active);
            MediaFormat format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels);
            format.setInteger(MediaFormat.KEY_BIT_RATE, 128000);
            format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
            MediaCodec encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            codec = encoder;
            checkActive(active);
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            if (m4a) {
                writeFrames(encoder, pcm, new M4aFile(output, limit), total, frameBytes, sampleRate, start, active);
                muxer.stop();
                releaseMuxer();
            } else {
                try (OutputStream aac = new BufferedOutputStream(Files.newOutputStream(output,
                        StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING, LinkOption.NOFOLLOW_LINKS))) {
                    writeFrames(encoder, pcm, new AdtsFile(aac, frequency, channels == 8 ? 7 : channels, limit),
                            total, frameBytes, sampleRate, start, active);
                }
            }
        }
    }

    private interface SampleSink {
        default void format(MediaFormat format) throws IOException {}
        void write(ByteBuffer buffer, MediaCodec.BufferInfo info) throws IOException;
    }

    private static final class AdtsFile implements SampleSink {
        private final OutputStream out;
        private final long limit;
        private long written;
        private final byte[] payload = new byte[MAX_FRAME_BYTES - HEADER_BYTES];
        private final byte[] header;
        AdtsFile(OutputStream out, int frequency, int channelConfig, long limit) {
            this.out = out;
            this.limit = limit;
            header = new byte[]{(byte) 0xff, (byte) 0xf1, (byte) (0x40 | frequency << 2 | channelConfig >> 2),
                    (byte) ((channelConfig & 3) << 6), 0, 0, (byte) 0xfc};
        }
        @Override public void write(ByteBuffer buffer, MediaCodec.BufferInfo info) throws IOException {
            int bytes = info.size + HEADER_BYTES;
            if (bytes > limit - written) throw new IOException("PL AAC output capacity");
            buffer.get(payload, 0, info.size);
            header[3] = (byte) ((header[3] & 0xc0) | bytes >> 11);
            header[4] = (byte) (bytes >> 3);
            header[5] = (byte) ((bytes & 7) << 5 | 0x1f);
            out.write(header);
            out.write(payload, 0, info.size);
            written += bytes;
        }
    }

    private final class M4aFile implements SampleSink {
        private final Path output;
        private final long limit;
        private final MediaCodec.BufferInfo sampleInfo = new MediaCodec.BufferInfo();
        private MediaFormat format;
        private int track, samples;
        private long written, lastTime = -1;
        M4aFile(Path output, long limit) { this.output = output; this.limit = limit; }
        @Override public void format(MediaFormat next) throws IOException {
            if (muxer != null) throw new IOException("PL M4A track format changed");
            format = next;
        }
        @Override public void write(ByteBuffer buffer, MediaCodec.BufferInfo info) throws IOException {
            // Reserve space for ftyp/moov and single-track sample/chunk tables before offering a sample.
            // Native completion is checked against the actual file length again before rename.
            long remaining = limit - written - M4A_HEADER_RESERVE - (samples + 1L) * M4A_TABLE_BYTES_PER_SAMPLE;
            if (samples >= ScriptPluginSettings.PCM_M4A_MAX_SAMPLES || info.size > remaining
                    || info.presentationTimeUs < 0 || info.presentationTimeUs < lastTime)
                throw new IOException("PL M4A sample capacity or time");
            if (muxer == null) {
                muxer = new MediaMuxer(output.toString(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                track = muxer.addTrack(format);
                muxer.start();
            }
            sampleInfo.set(info.offset, info.size, info.presentationTimeUs,
                    info.flags & ~MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            muxer.writeSampleData(track, buffer, sampleInfo);
            written += info.size;
            samples++;
            lastTime = info.presentationTimeUs;
        }
    }

    private static void writeFrames(MediaCodec codec, FileChannel pcm, SampleSink sink, long total, int frameBytes,
                                    int sampleRate, long start, BooleanSupplier active) throws IOException {
        var info = new MediaCodec.BufferInfo();
        long consumed = 0, progress = start;
        boolean inputDone = false, sawSample = false, hasFormat = false;
        while (true) {
            checkActive(active);
            long now = SystemClock.elapsedRealtime();
            if (now - start >= 30000 || now - progress >= 2000) throw new IOException("PL AAC encoder deadline");
            if (!inputDone) {
                int index = codec.dequeueInputBuffer(TIMEOUT_US);
                if (index >= 0) {
                    checkActive(active);
                    long timeUs = consumed / frameBytes * 1000000L / sampleRate;
                    if (consumed == total) {
                        if (pcm.size() != total) throw new IOException("PL PCM size changed");
                        codec.queueInputBuffer(index, 0, 0, timeUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        inputDone = true;
                    } else {
                        ByteBuffer buffer = codec.getInputBuffer(index);
                        if (buffer == null) throw new IOException("PL AAC input buffer missing");
                        buffer.clear();
                        int room = Math.min(4096, buffer.remaining());
                        int size = (int) Math.min(total - consumed, room - room % frameBytes);
                        if (size == 0) throw new IOException("PL AAC input buffer too small");
                        buffer.limit(size);
                        while (buffer.hasRemaining()) if (pcm.read(buffer) <= 0) throw new IOException("PL PCM input truncated");
                        codec.queueInputBuffer(index, 0, size, timeUs, 0);
                        consumed += size;
                    }
                    progress = SystemClock.elapsedRealtime();
                }
            }
            int index = codec.dequeueOutputBuffer(info, TIMEOUT_US);
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                sendFormat(codec, sink, sampleRate, frameBytes);
                hasFormat = true;
            }
            if (index < 0) continue;
            boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            try {
                checkActive(active);
                if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    if ((info.flags & MediaCodec.BUFFER_FLAG_PARTIAL_FRAME) != 0 || info.size > MAX_FRAME_BYTES - HEADER_BYTES)
                        throw new IOException("PL AAC frame capacity");
                    ByteBuffer buffer = codec.getOutputBuffer(index);
                    if (buffer == null || info.offset < 0 || info.offset > buffer.capacity() - info.size)
                        throw new IOException("PL AAC output buffer range");
                    buffer.limit(info.offset + info.size).position(info.offset);
                    if (!hasFormat) {
                        sendFormat(codec, sink, sampleRate, frameBytes);
                        hasFormat = true;
                    }
                    sink.write(buffer, info);
                    sawSample = true;
                    progress = SystemClock.elapsedRealtime();
                }
            } finally { codec.releaseOutputBuffer(index, false); }
            if (eos) {
                checkActive(active);
                if (!inputDone || !sawSample) throw new IOException("PL AAC incomplete output");
                return;
            }
        }
    }

    private static void sendFormat(MediaCodec codec, SampleSink sink, int sampleRate, int frameBytes) throws IOException {
        MediaFormat format = codec.getOutputFormat();
        if (format.getInteger(MediaFormat.KEY_SAMPLE_RATE) != sampleRate
                || format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) != frameBytes / 2)
            throw new IOException("PL AAC output format changed");
        sink.format(format);
    }

    private static int frequencyIndex(int rate) {
        for (int i = 0; i < RATES.length; i++) if (RATES[i] == rate) return i;
        return -1;
    }

    private static void checkActive(BooleanSupplier active) throws IOException {
        if (!active.getAsBoolean() || Thread.currentThread().isInterrupted()) throw new IOException("PL AAC cancelled");
    }

    void finished(Path output) {
        if (muxer != null || decoder != null) failedStage = output;
        inUse = false;
    }

    boolean holdsStage(Path path) { return path.equals(failedStage); }

    private void releaseMuxer() {
        MediaMuxer held = muxer;
        if (held != null) {
            held.release();
            muxer = null;
        }
    }

    @Override public void close() throws IOException {
        if (inUse || Looper.myLooper() == Looper.getMainLooper() || !releasing.compareAndSet(false, true)) return;
        try {
            try { releaseDecoder(); }
            finally {
                try { releaseMuxer(); }
                finally {
                    MediaCodec held = codec;
                    if (held != null) {
                        held.release();
                        codec = null;
                    }
                }
            }
            try {
                Path failed = failedStage;
                if (failed != null) {
                    Files.deleteIfExists(failed);
                    failedStage = null;
                }
            } finally {
                Path pcm = scratch;
                if (pcm != null) {
                    Files.deleteIfExists(pcm);
                    scratch = null;
                }
            }
        } catch (LinkageError failure) { throw new IOException("PL media release unavailable", failure); }
        finally { releasing.set(false); }
    }

    @Override public boolean cleanupComplete() {
        return !inUse && decoder == null && codec == null && muxer == null && failedStage == null && scratch == null;
    }
}
