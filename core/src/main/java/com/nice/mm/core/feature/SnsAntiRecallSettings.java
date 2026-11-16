package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Independent moment/comment switches and restorable deletion markers. */
public final class SnsAntiRecallSettings {
    public static final String ID = "sns_anti_recall";
    public static final String ROUTE = "sns-anti-recall";
    public static final String TITLE = "朋友圈防撤回";
    public static final String DEFAULT_MARK_TEXT = "[已删除]";
    public static final int MAX_MARK_LENGTH = 64;

    public static final SettingKey<Boolean> ENABLED = flag("enabled");
    public static final SettingKey<Boolean> COMMENT_ENABLED = flag("comment_enabled");
    public static final SettingKey<Boolean> CUSTOM_MARK_ENABLED = flag("custom_mark_enabled");
    public static final SettingKey<String> CUSTOM_MARK_TEXT = text("custom_mark_text");
    public static final SettingKey<Boolean> COMMENT_CUSTOM_MARK_ENABLED = flag("comment_custom_mark_enabled");
    public static final SettingKey<String> COMMENT_CUSTOM_MARK_TEXT = text("comment_custom_mark_text");
    public static final SettingKey<Boolean> FORCE_LEGACY_PROFILE = flag("force_legacy_profile");

    public static final List<SettingKey<Boolean>> ACTIVATION_SWITCHES = List.of(ENABLED, COMMENT_ENABLED);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(
            ENABLED, COMMENT_ENABLED, CUSTOM_MARK_ENABLED, CUSTOM_MARK_TEXT,
            COMMENT_CUSTOM_MARK_ENABLED, COMMENT_CUSTOM_MARK_TEXT, FORCE_LEGACY_PROFILE);

    private SnsAntiRecallSettings() { }

    private static SettingKey<Boolean> flag(String name) {
        return new SettingKey<>(ID + "." + name, ID, Boolean.class, false, 1,
                BackupPolicy.INCLUDE, value -> true);
    }

    private static SettingKey<String> text(String name) {
        return new SettingKey<>(ID + "." + name, ID, String.class, DEFAULT_MARK_TEXT, 1,
                BackupPolicy.INCLUDE, value -> value.length() <= MAX_MARK_LENGTH);
    }

    /** Shared by the editor and runtime; blank text uses the original deletion marker. */
    public static String normalizeMarkText(String raw) {
        if (raw == null) return DEFAULT_MARK_TEXT;
        int start = 0;
        int end = raw.length();
        while (start < end && whitespace(raw.charAt(start))) start++;
        while (end > start && whitespace(raw.charAt(end - 1))) end--;
        return start == end ? DEFAULT_MARK_TEXT : raw.substring(start, end);
    }

    private static boolean whitespace(char value) {
        return Character.isWhitespace(value) || Character.isSpaceChar(value);
    }
}
