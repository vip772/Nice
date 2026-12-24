package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Preview sub-settings. Keep the original storage key and separate tap resource budget. */
public final class VoicePlaybackTakeoverSettings {
    public static final String ID = "voice_playback_takeover";
    public static final String TITLE = "接管微信语音播放";
    public static final String ROUTE = "voice-playback-takeover";
    public static final long STATE_BYTES = VoicePreviewSettings.STATE_BYTES;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final String ICON = "icon";
    public static final String CAPSULE = "capsule";
    public static final SettingKey<Boolean> FLOATING = new SettingKey<>(ID + ".floating", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final SettingKey<String> STYLE = new SettingKey<>(ID + ".floating_style", ID,
            String.class, ICON, 1, BackupPolicy.INCLUDE, value -> ICON.equals(value) || CAPSULE.equals(value));
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, FLOATING, STYLE);

    public static boolean floatingIn(java.util.Map<String, ?> values) {
        return Boolean.TRUE.equals(values.get(VoicePreviewSettings.ENABLED.id()))
                && Boolean.TRUE.equals(values.get(ENABLED.id())) && Boolean.TRUE.equals(values.get(FLOATING.id()));
    }
    private VoicePlaybackTakeoverSettings() { }
}