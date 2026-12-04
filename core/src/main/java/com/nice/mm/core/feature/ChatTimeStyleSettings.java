package com.nice.mm.core.feature;
import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;
/** Activation is an independent opt-in; mode and format survive disabling. */
public final class ChatTimeStyleSettings {
    public static final String ID = "chat_time_style";
    public static final String TITLE = "系统时间样式";
    public static final String ROUTE = "system-time-style";
    public static final String MODE_ORIGINAL = "original", MODE_CUSTOM = "custom", MODE_HIDDEN = "hidden";
    public static final String DEFAULT_TIME_FORMAT = "yyyy-MM-dd HH:mm:ss";
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final SettingKey<String> MODE = new SettingKey<>(ID + ".mode", ID,
            String.class, MODE_ORIGINAL, 1, BackupPolicy.INCLUDE,
            value -> List.of(MODE_ORIGINAL, MODE_CUSTOM, MODE_HIDDEN).contains(value));
    // Keep source fallback behavior for invalid SimpleDateFormat patterns.
    public static final SettingKey<String> FORMAT = new SettingKey<>(ID + ".format", ID,
            String.class, DEFAULT_TIME_FORMAT, 1, BackupPolicy.INCLUDE, value -> value.length() <= 256);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, MODE, FORMAT);
    public static String normalizeMode(String value) {
        return MODE_CUSTOM.equals(value) || MODE_HIDDEN.equals(value) ? value : MODE_ORIGINAL;
    }
    private ChatTimeStyleSettings() { }
}
