package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Only the switches and recipes are configuration. The voice library is user media, never a backup payload. */
public final class VoicePanelSettings {
    public static final String ID = "voice_panel";
    public static final String TITLE = "语音面板";
    public static final String ROUTE = "voice-panel";
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final SettingKey<Boolean> HIFI = new SettingKey<>(ID + ".hifi", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final SettingKey<String> LOCAL_TONE = tone("local_tone", "0");
    public static final SettingKey<String> MUSIC_TONE = tone("music_tone", "2");
    private static SettingKey<String> tone(String name, String initial) {
        return new SettingKey<>(ID + "." + name, ID, String.class, initial, 1, BackupPolicy.INCLUDE,
                value -> VoiceHiFi.parse(value) != null);
    }
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, HIFI, LOCAL_TONE, MUSIC_TONE);
    // One message and parser scratch, one bounded directory snapshot + reply, no audio buffers in the cache.
    public static final long STATE_BYTES = 4L * 1024 * 1024;
    public static final int MAX_GROUPS = 64;
    public static final int MAX_ROWS = 512;
    public static final int MAX_SONGS = 20;
    private VoicePanelSettings() { }
}
