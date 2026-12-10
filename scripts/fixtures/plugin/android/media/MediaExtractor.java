package android.media;

import android.os.Looper;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/** Android extraction double: one video track then either an audio track or no usable track. */
public final class MediaExtractor {
    public static volatile Consumer<MediaExtractor> setup = extractor -> {};
    public boolean released, videoOnly, failOpen;
    public int releases, releaseFailures, selected = -1, inspected;
    public Runnable inRead;
    private boolean ended;
    public MediaExtractor() { worker(); setup.accept(this); }
    public void setDataSource(String path) throws IOException {
        if (failOpen || !Files.isRegularFile(Path.of(path))) throw new IOException("Fixture source unavailable");
    }
    public int getTrackCount() { return 2; }
    public MediaFormat getTrackFormat(int track) {
        inspected++;
        return MediaFormat.createAudioFormat(track == 1 && !videoOnly ? MediaFormat.MIMETYPE_AUDIO_AAC : "video/avc", 44100, 2);
    }
    public void selectTrack(int track) {
        if (track != 1 || videoOnly) throw new AssertionError("Selected non-audio track");
        selected = track;
    }
    public int readSampleData(ByteBuffer data, int offset) {
        if (inRead != null) inRead.run();
        if (selected != 1 || offset != 0 || released) throw new AssertionError("Invalid source read");
        if (ended) return -1;
        data.put((byte) 42);
        return 1;
    }
    public long getSampleTime() { return 700; }
    public boolean advance() { ended = true; return false; }
    public void release() {
        worker();
        releases++;
        if (releaseFailures > 0) { releaseFailures--; throw new IllegalStateException("Fixture extractor release"); }
        if (released) throw new AssertionError("Double extractor release");
        released = true;
    }
    private static void worker() {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new AssertionError("Extractor on main");
    }
}
