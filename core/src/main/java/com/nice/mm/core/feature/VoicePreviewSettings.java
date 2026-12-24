package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Independent menu owner; file preparation uses the feature's audio worker slot. */
public final class VoicePreviewSettings {
    public static final String ID = "voice_preview";
    public static final String TITLE = "语音消息预览";
    public static final String ROUTE = "voice-preview";
    public static final long MAX_AUDIO_BYTES = 10L * 1024 * 1024;
    // Preserve the 24 MiB playback envelope and charge the same 24 MiB directory/picker
    // working set as multi-voice forwarding. This is admission weight, not measured RAM.
    static final long PLAYBACK_BYTES = 2 * MAX_AUDIO_BYTES + 4L * 1024 * 1024 + MultiVoiceForwardSettings.STATE_BYTES;
    // Only the menu owner hosts the floating control. Textures + grids + bounded decoder scratch.
    public static final long STATE_BYTES = PLAYBACK_BYTES + 3L * 1024 * 1024;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);
    private VoicePreviewSettings() { }
}
