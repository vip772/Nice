package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Independent voice operation; all user configuration participates in standard backup. */
public final class ChatVoiceSaveSettings {
    public static final String ID = "chat_voice_save";
    public static final String TITLE = "聊天语音保存";
    public static final String ROUTE = "chat-voice-save";
    public static final long STATE_BYTES = 512L * 1024;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);
    private ChatVoiceSaveSettings() { }
}
