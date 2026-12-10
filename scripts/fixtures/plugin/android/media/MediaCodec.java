package android.media;

import android.os.SystemClock;
import android.os.Looper;
import android.view.Surface;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Records input geometry and emits synthetic output buffers; never invokes Android codec code. */
public final class MediaCodec {
    public static volatile Supplier<MediaCodec> factory = MediaCodec::new;
    public static volatile Supplier<MediaCodec> decodeFactory = MediaCodec::new;
    public static final int CONFIGURE_FLAG_ENCODE = 1, BUFFER_FLAG_CODEC_CONFIG = 2, BUFFER_FLAG_END_OF_STREAM = 4;
    public static final int BUFFER_FLAG_PARTIAL_FRAME = 8, INFO_OUTPUT_FORMAT_CHANGED = -2, INFO_TRY_AGAIN_LATER = -1;
    public static final class BufferInfo {
        public int offset, size, flags;
        public long presentationTimeUs;
        public void set(int offset, int size, long time, int flags) {
            this.offset = offset; this.size = size; this.presentationTimeUs = time; this.flags = flags;
        }
    }
    public final List<Integer> sizes = new ArrayList<>();
    public final List<Long> times = new ArrayList<>();
    public final List<byte[]> captured = new ArrayList<>();
    public boolean capture;
    public byte[] decodedPcm = { (byte) 0xe8, 3, 0x48, (byte) 0xf4, (byte) 0xd4, (byte) 0xfe, (byte) 0xd0, 7 };
    public MediaFormat decodeFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 48000, 2);
    private boolean decoding;
    public boolean stall, badFormat, badConfigure, partial, released;
    public int outputs, releases, releaseFailures;
    public boolean dataAtEos;
    public int syntheticSampleCount = -1;
    private int syntheticSamples;
    public Runnable inDequeue;
    public MediaFormat format;
    private final ByteBuffer input = ByteBuffer.allocate(4099);
    private int outputCursor, pendingIndex;

    public static MediaCodec createEncoderByType(String mime) {
        if (!mime.equals(MediaFormat.MIMETYPE_AUDIO_AAC)) throw new AssertionError("Wrong encoder");
        return factory.get();
    }
    public static MediaCodec createDecoderByType(String mime) {
        if (!mime.equals(MediaFormat.MIMETYPE_AUDIO_AAC)) throw new AssertionError("Wrong decoder");
        MediaCodec value = decodeFactory.get();
        value.decoding = true;
        return value;
    }
    public void configure(MediaFormat format, Surface surface, MediaCrypto crypto, int flags) {
        if (badConfigure) throw new IllegalArgumentException("fixture configure failure");
        if (decoding && flags != 0) throw new AssertionError("Wrong decoder flags");
        if (!decoding && (flags != CONFIGURE_FLAG_ENCODE || format.getInteger(MediaFormat.KEY_AAC_PROFILE) != 2
                || format.getInteger(MediaFormat.KEY_BIT_RATE) != 128000
                || format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) != 16384)) throw new AssertionError("Wrong encoder settings");
        this.format = format;
    }
    public void start() { if (format == null) throw new AssertionError("Encoder not configured"); }
    public int dequeueInputBuffer(long timeout) {
        if (inDequeue != null) inDequeue.run();
        if (!stall) return 0;
        SystemClock.testNow += 1001;
        return INFO_TRY_AGAIN_LATER;
    }
    public ByteBuffer getInputBuffer(int index) { return input; }
    public ByteBuffer[] getInputBuffers() { return new ByteBuffer[]{input}; }
    public ByteBuffer[] getOutputBuffers() { return new ByteBuffer[]{getOutputBuffer(0)}; }
    public void stop() { if (released) throw new AssertionError("Encoder already released"); }
    public void queueInputBuffer(int index, int offset, int size, long pts, int flags) {
        if (size == 0 && flags != BUFFER_FLAG_END_OF_STREAM || size > 0 && input.position() != size)
            throw new AssertionError("Incorrect queued data");
        if (capture && size > 0) {
            byte[] bytes = new byte[size];
            input.duplicate().flip().get(bytes);
            captured.add(bytes);
        }
        sizes.add(size); times.add(pts);
    }
    public int dequeueOutputBuffer(BufferInfo info, long timeout) {
        if (stall) return INFO_TRY_AGAIN_LATER;
        if (outputCursor++ == 0) return INFO_OUTPUT_FORMAT_CHANGED;
        if (outputCursor == 2) {
            info.flags = BUFFER_FLAG_CODEC_CONFIG; info.size = 2; info.offset = 3; return 0;
        }
        if (syntheticSampleCount >= 0) {
            if (syntheticSamples < syntheticSampleCount) {
                info.set(3, 3, syntheticSamples++ * 100L, 0); return 0;
            }
            if (sizes.isEmpty() || sizes.get(sizes.size() - 1) != 0) return INFO_TRY_AGAIN_LATER;
            info.set(0, 0, syntheticSamples * 100L, BUFFER_FLAG_END_OF_STREAM); return 0;
        }
        if (pendingIndex == sizes.size()) return INFO_TRY_AGAIN_LATER;
        boolean end = sizes.get(pendingIndex++) == 0;
        info.flags = end ? BUFFER_FLAG_END_OF_STREAM : partial ? BUFFER_FLAG_PARTIAL_FRAME : 0;
        info.size = end && !dataAtEos ? 0 : decoding ? decodedPcm.length : 3; info.offset = 3;
        info.presentationTimeUs = times.get(pendingIndex - 1);
        return 0;
    }
    public MediaFormat getOutputFormat() { return decoding ? decodeFormat : badFormat ? MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 8000, 1) : format; }
    public ByteBuffer getOutputBuffer(int index) {
        if (!decoding) return ByteBuffer.wrap(new byte[]{99,98,97,7,8,9,96});
        var result = ByteBuffer.allocate(decodedPcm.length + 3);
        result.position(3); result.put(decodedPcm); result.clear(); return result;
    }
    public void releaseOutputBuffer(int index, boolean render) { outputs++; }
    public void release() {
        if (decoding && Looper.myLooper() == Looper.getMainLooper()) throw new AssertionError("Decoder release on main");
        releases++;
        if (releaseFailures > 0) { releaseFailures--; throw new IllegalStateException("fixture release failure"); }
        if (released) throw new AssertionError("Double release");
        released = true;
    }
}
