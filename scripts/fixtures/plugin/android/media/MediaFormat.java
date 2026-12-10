package android.media;

import java.util.HashMap;
import java.util.Map;

/** Minimal format contract used by the encoder double. */
public final class MediaFormat {
    public static final String MIMETYPE_AUDIO_AAC = "audio/mp4a-latm";
    public static final String KEY_SAMPLE_RATE = "sample-rate", KEY_CHANNEL_COUNT = "channel-count";
    public static final String KEY_BIT_RATE = "bitrate", KEY_AAC_PROFILE = "aac-profile", KEY_MAX_INPUT_SIZE = "max-input-size";
    public static final String KEY_MIME = "mime", KEY_PCM_ENCODING = "pcm-encoding";
    private String mime;
    private final Map<String, Integer> integers = new HashMap<>();

    public static MediaFormat createAudioFormat(String mime, int rate, int channels) {
        var media = new MediaFormat();
        media.mime = mime;
        media.setInteger(KEY_SAMPLE_RATE, rate);
        media.setInteger(KEY_CHANNEL_COUNT, channels);
        return media;
    }
    public void setInteger(String key, int value) { integers.put(key, value); }
    public String getString(String key) { return KEY_MIME.equals(key) ? mime : null; }
    public boolean containsKey(String key) { return integers.containsKey(key) || KEY_MIME.equals(key) && mime != null; }
    public int getInteger(String key) { return integers.get(key); }
}
