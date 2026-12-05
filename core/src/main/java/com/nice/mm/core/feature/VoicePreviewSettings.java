package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Independent menu owner; file preparation uses the feature's single worker slot. */
public final class VoicePreviewSettings {
    public static final String ID = "voice_preview";
    public static final String TITLE = "语音消息预览";
    public static final String ROUTE = "voice-preview";
    public static final long MAX_AUDIO_BYTES = 10L * 1024 * 1024;
    // One playing output plus one replacement being prepared, with bounded metadata.
    // Admission weights include file ownership; they do not measure native codec RAM.
    public static final long STATE_BYTES = 2 * MAX_AUDIO_BYTES + 4L * 1024 * 1024;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);
    private VoicePreviewSettings() { }
}
