package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Installs only the two normal chat voice tap targets; independent of the long-press menu. */
public final class VoicePlaybackTakeoverSettings {
    public static final String ID = "voice_playback_takeover";
    public static final String TITLE = "接管微信语音播放";
    public static final String ROUTE = "voice-playback-takeover";
    public static final long STATE_BYTES = VoicePreviewSettings.STATE_BYTES;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);
    private VoicePlaybackTakeoverSettings() { }
}