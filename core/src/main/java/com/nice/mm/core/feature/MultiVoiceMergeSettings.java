package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Independent voice operation; all user configuration participates in standard backup. */
public final class MultiVoiceMergeSettings {
    public static final String ID = "multi_voice_merge";
    public static final String TITLE = "多选语音合并";
    public static final String ROUTE = "multi-voice-merge";
    public static final long STATE_BYTES = 24L * 1024 * 1024;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);
    private MultiVoiceMergeSettings() { }
}
