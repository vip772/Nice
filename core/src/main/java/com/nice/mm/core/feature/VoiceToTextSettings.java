package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Independent switch and explicit contact/group scope, included in unified backup. */
public final class VoiceToTextSettings {
    public static final String ID = "voice_to_text";
    public static final String TITLE = "语音转文字";
    public static final String ROUTE = "voice-to-text";
    public static final int MAX_CHATS = 512;
    public static final long STATE_BYTES = 256L * 1024;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final SettingKey<String> CHATS = new SettingKey<>(ID + ".chats", ID,
            String.class, "", 1, BackupPolicy.INCLUDE, VoiceToTextSettings::validChats);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, CHATS);
    private VoiceToTextSettings() { }
    private static boolean validChats(String value) {
        if (value.isEmpty()) return true;
        if (value.length() > 64 * 1024) return false;
        String[] ids = value.split("\\|", -1);
        if (ids.length > MAX_CHATS) return false;
        Set<String> seen = new HashSet<>();
        for (String id : ids) {
            if (id.isBlank() || id.length() > 512 || !id.equals(id.trim()) ||
                    id.indexOf('\n') >= 0 || id.indexOf('\r') >= 0 || id.indexOf('\0') >= 0 || !seen.add(id)) return false;
        }
        return true;
    }
}
