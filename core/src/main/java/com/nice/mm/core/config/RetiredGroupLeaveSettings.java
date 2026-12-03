package com.nice.mm.core.config;

import com.nice.mm.core.feature.GroupLeaveMonitorSettings;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Read-only migration for the removed membership media and per-stage delay settings. */
public final class RetiredGroupLeaveSettings {
    private static final String PREFIX = GroupLeaveMonitorSettings.ID + ".";
    private static final List<SettingKey<?>> KEYS = definitions();
    private RetiredGroupLeaveSettings() { }

    private static List<SettingKey<?>> definitions() {
        List<SettingKey<?>> keys = new ArrayList<>();
        for (String field : List.of("media_order", "media_sequence", "join_images", "left_images",
                "join_voices", "left_voices", "join_emojis", "left_emojis", "join_videos", "left_videos",
                "join_files", "left_files", "join_favorites", "left_favorites")) {
            int max = field.equals("media_order") ? 16 : field.equals("media_sequence") ? 1024 : 65536;
            keys.add(new SettingKey<>(PREFIX + field, GroupLeaveMonitorSettings.ID, String.class, "", 1,
                    BackupPolicy.INCLUDE, value -> value.length() <= max && value.indexOf(0) < 0));
        }
        for (String field : List.of("prompt_delay_ms", "image_delay_ms", "voice_delay_ms", "emoji_delay_ms",
                "video_delay_ms", "file_delay_ms", "favorite_delay_ms"))
            keys.add(new SettingKey<>(PREFIX + field, GroupLeaveMonitorSettings.ID, Integer.class, 0, 1,
                    BackupPolicy.INCLUDE, value -> value >= 0 && value <= 600000));
        return List.copyOf(keys);
    }

    static void discard(ConfigSchema schema, Map<String, Object> values) throws IOException {
        if (schema.keys().stream().noneMatch(key -> key.id().equals(GroupLeaveMonitorSettings.ENABLED.id()))
                || schema.keys().stream().anyMatch(key -> key.id().equals(PREFIX + "media_order"))) return;
        for (SettingKey<?> key : KEYS) {
            if (!values.containsKey(key.id())) continue;
            if (!key.accepts(values.get(key.id()))) throw new IOException("Invalid retired group monitor setting");
            values.remove(key.id());
        }
    }

    /** Used only to identify obsolete attachments while reading an old archive. */
    public static ConfigSchema archiveSchema(ConfigSchema current) {
        if (current.keys().stream().noneMatch(key -> key.id().equals(GroupLeaveMonitorSettings.ENABLED.id()))) return current;
        List<SettingKey<?>> definitions = new ArrayList<>(current.keys());
        definitions.addAll(KEYS);
        return new ConfigSchema(definitions);
    }
}
