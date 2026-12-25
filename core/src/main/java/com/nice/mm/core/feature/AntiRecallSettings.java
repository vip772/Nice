package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Independent settings; no messages or host identities enter backup. */
public final class AntiRecallSettings {
    public static final String ID = "anti_recall";
    public static final String ROUTE = "anti-recall";
    public static final SettingKey<Boolean> ENABLED = flag("enabled", false);
    public static final SettingKey<Boolean> KEEP_SELF = flag("keep_self", false);
    public static final SettingKey<Boolean> NOTICE = flag("notice", true);
    public static final SettingKey<Boolean> NOTICE_MARKER = flag("notice_marker", true);
    // One shared renderer, at most 64 row tracks; no bitmaps.
    public static final int MOTION_BYTES = 24 * 1024;
    public static final int MIN_PERIOD = 300, MAX_PERIOD = 5000, MIN_WIDTH = 1, MAX_WIDTH = 12;
    public static final SettingKey<Boolean> DYNAMIC = flag("dynamic", false);
    public static final SettingKey<Integer> STYLE = number("dynamic_style", 0, 0, 2);
    public static final SettingKey<Integer> PERIOD = number("dynamic_period", 2400, MIN_PERIOD, MAX_PERIOD);
    public static final SettingKey<Integer> WIDTH = number("dynamic_width", 3, MIN_WIDTH, MAX_WIDTH);
    private static final String STOP = "#[0-9a-fA-F]{6}(?:[0-9a-fA-F]{2})?";
    private static final java.util.regex.Pattern GRADIENT = java.util.regex.Pattern.compile(STOP + "," + STOP + "," + STOP);
    public static final SettingKey<String> COLORS = new SettingKey<>(ID + ".dynamic_colors", ID,
            String.class, "#FF4D67,#7C6BFF,#FFC857", 1, BackupPolicy.INCLUDE,
            value -> value.length() <= 29 && GRADIENT.matcher(value).matches());
    public static final SettingKey<String> NOTICE_TEXT = new SettingKey<>(ID + ".notice_text", ID,
            String.class, "{name}撤回了上一条消息 {content}", 2, BackupPolicy.INCLUDE,
            AntiRecallSettings::validNoticeTemplate);
    public static final SettingKey<String> NOTICE_TIME_FORMAT = new SettingKey<>(ID + ".notice_time_format", ID,
            String.class, "yyyy-MM-dd HH:mm:ss", 1, BackupPolicy.INCLUDE,
            AntiRecallSettings::validNoticeTimeFormat);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, KEEP_SELF, NOTICE, NOTICE_MARKER,
            NOTICE_TEXT, NOTICE_TIME_FORMAT, DYNAMIC, STYLE, COLORS, PERIOD, WIDTH);
    private static SettingKey<Integer> number(String name, int value, int min, int max) {
        return new SettingKey<>(ID + "." + name, ID, Integer.class, value, 1, BackupPolicy.INCLUDE,
                n -> n >= min && n <= max);
    }
    public static boolean visual(java.util.Map<String, Object> values) {
        return Boolean.TRUE.equals(values.get(NOTICE_MARKER.id())) || Boolean.TRUE.equals(values.get(DYNAMIC.id()));
    }
    private AntiRecallSettings() { }
    private static boolean validNoticeTemplate(String value) {
        return !value.isBlank() && value.length() <= 200 && value.chars().noneMatch(Character::isISOControl);
    }
    public static boolean validNoticeTimeFormat(String value) {
        if (value == null || value.isBlank() || value.length() > 64 || value.chars().anyMatch(Character::isISOControl)) return false;
        try { new java.text.SimpleDateFormat(value, java.util.Locale.ROOT); return true; }
        catch (IllegalArgumentException failure) { return false; }
    }
    private static SettingKey<Boolean> flag(String name, boolean defaults) {
        return new SettingKey<>(ID + "." + name, ID, Boolean.class, defaults, 1,
                BackupPolicy.INCLUDE, value -> true);
    }
}
