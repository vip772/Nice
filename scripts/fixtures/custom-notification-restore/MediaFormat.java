package android.media;

/** Restore-only track metadata double paired with MediaExtractor. */
public final class MediaFormat {
    public static final String KEY_MIME = "mime";
    private final String mime;
    public MediaFormat(String mime) { this.mime = mime; }
    public String getString(String key) { return KEY_MIME.equals(key) ? mime : null; }
}
