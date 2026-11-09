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
    public static final SettingKey<String> NOTICE_TEXT = new SettingKey<>(ID + ".notice_text", ID,
            String.class, "{name}撤回了上一条消息 {content}", 2, BackupPolicy.INCLUDE,
            AntiRecallSettings::validNoticeTemplate);
    public static final SettingKey<String> NOTICE_TIME_FORMAT = new SettingKey<>(ID + ".notice_time_format", ID,
            String.class, "yyyy-MM-dd HH:mm:ss", 1, BackupPolicy.INCLUDE,
            AntiRecallSettings::validNoticeTimeFormat);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, KEEP_SELF, NOTICE, NOTICE_MARKER,
            NOTICE_TEXT, NOTICE_TIME_FORMAT);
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
