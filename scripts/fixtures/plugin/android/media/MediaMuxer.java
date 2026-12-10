package android.media;

import android.os.Looper;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Records codec-to-muxer calls and stage lifetime; writes markers, not a playable MP4. */
public final class MediaMuxer {
    public static final class OutputFormat { public static final int MUXER_OUTPUT_MPEG_4 = 0; }
    public static volatile Consumer<MediaMuxer> setup = muxer -> {};
    public final Path path;
    public final List<Long> times = new ArrayList<>();
    public volatile int releaseCalls;
    public int releaseFailures, stopFailures, padding, writes;
    public boolean writeFails, released;
    public MediaFormat format;
    public Runnable inWrite;
    private final OutputStream file;
    private boolean started, stopped;

    public MediaMuxer(String path, int container) throws IOException {
        worker();
        if (container != OutputFormat.MUXER_OUTPUT_MPEG_4) throw new AssertionError("Non-MP4 container");
        this.path = Path.of(path);
        setup.accept(this);
        file = Files.newOutputStream(this.path, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
    }
    public int addTrack(MediaFormat format) {
        worker();
        if (this.format != null || started || released) throw new AssertionError("Incorrect track state");
        this.format = format;
        return 0;
    }
    public void start() {
        worker();
        if (format == null || started || released) throw new AssertionError("Incorrect start state");
        started = true;
        append(new byte[]{'m', 'u', 'x', ':'});
    }
    public void writeSampleData(int track, ByteBuffer buffer, MediaCodec.BufferInfo info) {
        worker();
        if (inWrite != null) inWrite.run();
        if (!started || stopped || released || track != 0 || info.size != 3 || info.offset != 3
                || buffer.position() != 3 || buffer.limit() != 6 || info.flags != 0)
            throw new AssertionError("Invalid sample, config or EOS forwarded");
        if (writeFails) throw new IllegalStateException("fixture write failure");
        byte[] bytes = new byte[info.size];
        buffer.duplicate().get(bytes);
        append(bytes);
        writes++;
        times.add(info.presentationTimeUs);
    }
    public void stop() {
        worker();
        if (!started || stopped || released) throw new AssertionError("Incorrect stop state");
        if (stopFailures > 0) { stopFailures--; throw new IllegalStateException("fixture stop failure"); }
        append(new byte[]{'e', 'n', 'd'});
        if (padding > 0) append(new byte[padding]);
        stopped = true;
    }
    public void release() {
        worker();
        if (released) throw new AssertionError("Double muxer release");
        releaseCalls++;
        if (releaseFailures > 0) { releaseFailures--; throw new IllegalStateException("fixture release failure"); }
        if (started && !stopped) stop();
        try { file.close(); } catch (IOException failure) { throw new UncheckedIOException(failure); }
        released = true;
    }
    private static void worker() {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new AssertionError("Muxer on main thread");
    }
    private void append(byte[] bytes) {
        try { file.write(bytes); } catch (IOException failure) { throw new UncheckedIOException(failure); }
    }
}
