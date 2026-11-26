package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Native message colour syntax and defaults, persisted and backed up by Nice. */
public final class MessageTextColorSettings {
    public static final int STATE_BYTES = 2 * 1024 * 1024;
    public static final String ID = "message_text_color";
    public static final String TITLE = "消息文本颜色";
    public static final String GROUP_ROUTE = "text-color";
    public static final String GROUP_TITLE = "文本颜色与气泡";
    public static final String ROUTE = GROUP_ROUTE + "/message";
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final SettingKey<String> LEFT_LIGHT = color("left_light", "#FF000000");
    public static final SettingKey<String> RIGHT_LIGHT = color("right_light", "#FF000000");
    public static final SettingKey<String> LEFT_DARK = color("left_dark", "#FFFFFFFF");
    public static final SettingKey<String> RIGHT_DARK = color("right_dark", "#FF000000");
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, LEFT_LIGHT, RIGHT_LIGHT, LEFT_DARK, RIGHT_DARK);

    private static SettingKey<String> color(String name, String fallback) {
        return new SettingKey<>(ID + "." + name, ID, String.class, fallback, 1,
                BackupPolicy.INCLUDE, value -> !value.isEmpty() && value.length() <= 19
                        && value.equals(cleanColorSpec(value)));
    }
    public static String cleanColorSpec(String value) {
        var parts = new ArrayList<String>(2);
        for (String part : (value == null ? "" : value).split(",", -1)) {
            String color = cleanColor(part);
            if (!color.isEmpty()) parts.add(color);
            if (parts.size() == 2) break;
        }
        if (parts.isEmpty()) return "";
        return parts.size() == 1 || parts.get(0).equals(parts.get(1))
                ? parts.get(0) : parts.get(0) + "," + parts.get(1);
    }
    public static String cleanColor(String value) {
        String raw = value == null ? "" : value.trim();
        if (raw.isEmpty()) return "";
        String hex = raw.startsWith("#") ? raw.substring(1) : raw;
        if (hex.length() != 6 && hex.length() != 8) return "";
        for (int index = 0; index < hex.length(); index++) {
            char c = hex.charAt(index);
            if (!(c >= '0' && c <= '9' || c >= 'a' && c <= 'f' || c >= 'A' && c <= 'F')) return "";
        }
        return "#" + hex.toUpperCase(Locale.ROOT);
    }
    private MessageTextColorSettings() { }
}
