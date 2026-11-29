package android.media;

/** Explicit restore-only audio ABI: RIFF marks one audio track; no native decoding is claimed. */
public final class MediaExtractor {
    public static boolean failSource, failFormat, failRelease, interruptSource;
    public static int opened, released;
    private boolean audio, closed;
    public MediaExtractor() { opened++; }
    public void setDataSource(String path) throws java.io.IOException {
        if (failSource) throw new java.io.IOException("fixture extractor source refusal");
        try (var input = new java.io.FileInputStream(path)) {
            audio = input.read() == 'R' && input.read() == 'I' && input.read() == 'F' && input.read() == 'F';
        }
        if (interruptSource) Thread.currentThread().interrupt();
    }
    public int getTrackCount() { return 1; }
    public MediaFormat getTrackFormat(int index) {
        if (failFormat) throw new IllegalArgumentException("fixture format refusal");
        return new MediaFormat(audio ? "audio/fixture" : "video/fixture");
    }
    public void release() {
        if (closed) throw new AssertionError("extractor released twice");
        closed = true; released++;
        if (failRelease) throw new IllegalStateException("fixture extractor release refusal");
    }
}
