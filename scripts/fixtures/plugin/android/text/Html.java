package android.text;
/** Small deterministic stand-in; real Android display-text decoding is a device check. */
public final class Html {
    public static final int FROM_HTML_MODE_LEGACY = 0;
    public static CharSequence fromHtml(String raw, int flags) {
        return raw.replaceAll("<[^>]*>", "").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
    }
}
