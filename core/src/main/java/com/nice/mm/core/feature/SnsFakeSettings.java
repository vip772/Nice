package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Portable user settings and account-partitioned local records. No foreign account replay. */
public final class SnsFakeSettings {
    public static final String LIKE_ID = "sns_fake_like";
    public static final String LIKE_ROUTE = "sns-fake-like";
    public static final String LIKE_TITLE = "朋友圈伪集赞";
    public static final SettingKey<Boolean> LIKE_ENABLED = new SettingKey<>(LIKE_ID + ".enabled", LIKE_ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, v -> true);
    public static final SettingKey<Boolean> LIKE_USE_NON_FRIENDS = new SettingKey<>(LIKE_ID + ".use_non_friends", LIKE_ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, v -> true);
    public static final SettingKey<Boolean> LIKE_RANDOM_ORDER = new SettingKey<>(LIKE_ID + ".random_order", LIKE_ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, v -> true);
    public static final SettingKey<Boolean> LIKE_AUTO_SELECT = new SettingKey<>(LIKE_ID + ".auto_select", LIKE_ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, v -> true);
    public static final SettingKey<Integer> LIKE_AUTO_SELECT_COUNT = new SettingKey<>(LIKE_ID + ".auto_select_count", LIKE_ID, Integer.class, 50, 1, BackupPolicy.INCLUDE, v -> v >= 1);
    public static final SettingKey<String> LIKE_EXCLUDED_IDS = new SettingKey<>(LIKE_ID + ".excluded_ids", LIKE_ID, String.class, "[]", 1, BackupPolicy.INCLUDE, v -> v.length() <= 262144);
    public static final SettingKey<Boolean> LIKE_HIDE_MENU = new SettingKey<>(LIKE_ID + ".hide_menu", LIKE_ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, v -> true);
    public static final SettingKey<String> LIKE_MENU_TEXT = new SettingKey<>(LIKE_ID + ".menu_text", LIKE_ID, String.class, "伪集赞", 1, BackupPolicy.INCLUDE, v -> v.length() <= 256);
    public static final SettingKey<String> LIKE_ENTRIES = new SettingKey<>(LIKE_ID + ".entries", LIKE_ID, String.class, "{}", 1, BackupPolicy.INCLUDE, v -> v.length() <= 262144);
    public static final SettingKey<Integer> LIKE_CLEAR_REQUEST = new SettingKey<>(LIKE_ID + ".clear_request", LIKE_ID, Integer.class, 0, 1, BackupPolicy.INCLUDE, v -> v >= 0);
    public static final List<SettingKey<?>> LIKE_SETTINGS = List.of(LIKE_ENABLED, LIKE_USE_NON_FRIENDS, LIKE_RANDOM_ORDER, LIKE_AUTO_SELECT, LIKE_AUTO_SELECT_COUNT, LIKE_EXCLUDED_IDS, LIKE_HIDE_MENU, LIKE_MENU_TEXT, LIKE_ENTRIES, LIKE_CLEAR_REQUEST);

    public static final String COMMENT_ID = "sns_fake_comment";
    public static final String COMMENT_ROUTE = "sns-fake-comment";
    public static final String COMMENT_TITLE = "朋友圈伪评论";
    public static final SettingKey<Boolean> COMMENT_ENABLED = new SettingKey<>(COMMENT_ID + ".enabled", COMMENT_ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, v -> true);
    public static final SettingKey<Boolean> COMMENT_USE_NON_FRIENDS = new SettingKey<>(COMMENT_ID + ".use_non_friends", COMMENT_ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, v -> true);
    public static final SettingKey<Boolean> COMMENT_HIDE_MENU = new SettingKey<>(COMMENT_ID + ".hide_menu", COMMENT_ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, v -> true);
    public static final SettingKey<String> COMMENT_MENU_TEXT = new SettingKey<>(COMMENT_ID + ".menu_text", COMMENT_ID, String.class, "伪评论", 1, BackupPolicy.INCLUDE, v -> v.length() <= 256);
    public static final SettingKey<Boolean> COMMENT_RANDOM_CONTENT = new SettingKey<>(COMMENT_ID + ".random_content", COMMENT_ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, v -> true);
    public static final SettingKey<String> COMMENT_CONTENTS = new SettingKey<>(COMMENT_ID + ".contents", COMMENT_ID, String.class, "[]", 1, BackupPolicy.INCLUDE, v -> v.length() <= 262144);
    public static final SettingKey<String> COMMENT_ENTRIES = new SettingKey<>(COMMENT_ID + ".entries", COMMENT_ID, String.class, "{}", 1, BackupPolicy.INCLUDE, v -> v.length() <= 262144);
    public static final SettingKey<Integer> COMMENT_CLEAR_REQUEST = new SettingKey<>(COMMENT_ID + ".clear_request", COMMENT_ID, Integer.class, 0, 1, BackupPolicy.INCLUDE, v -> v >= 0);
    public static final List<SettingKey<?>> COMMENT_SETTINGS = List.of(COMMENT_ENABLED, COMMENT_USE_NON_FRIENDS, COMMENT_HIDE_MENU, COMMENT_MENU_TEXT, COMMENT_RANDOM_CONTENT, COMMENT_CONTENTS, COMMENT_ENTRIES, COMMENT_CLEAR_REQUEST);

    public static final String FORWARD_ID = "sns_fake_forward";
    public static final String FORWARD_ROUTE = "sns-fake-forward";
    public static final String FORWARD_TITLE = "朋友圈伪转发";
    public static final SettingKey<Boolean> FORWARD_ENABLED = new SettingKey<>(FORWARD_ID + ".enabled", FORWARD_ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, v -> true);
    public static final SettingKey<Boolean> FORWARD_HIDE_MENU = new SettingKey<>(FORWARD_ID + ".hide_menu", FORWARD_ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, v -> true);
    public static final SettingKey<String> FORWARD_MENU_TEXT = new SettingKey<>(FORWARD_ID + ".menu_text", FORWARD_ID, String.class, "伪转发", 1, BackupPolicy.INCLUDE, v -> v.length() <= 256);
    public static final SettingKey<Boolean> FORWARD_DEBUG_LOG = new SettingKey<>(FORWARD_ID + ".debug_log", FORWARD_ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, v -> true);
    public static final SettingKey<String> FORWARD_IDS = new SettingKey<>(FORWARD_ID + ".ids", FORWARD_ID, String.class, "{}", 1, BackupPolicy.INCLUDE, v -> v.length() <= 262144);
    public static final SettingKey<Integer> FORWARD_CLEAR_REQUEST = new SettingKey<>(FORWARD_ID + ".clear_request", FORWARD_ID, Integer.class, 0, 1, BackupPolicy.INCLUDE, v -> v >= 0);
    public static final List<SettingKey<?>> FORWARD_SETTINGS = List.of(FORWARD_ENABLED, FORWARD_HIDE_MENU, FORWARD_MENU_TEXT, FORWARD_DEBUG_LOG, FORWARD_IDS, FORWARD_CLEAR_REQUEST);

    public record Keys(SettingKey<Boolean> enabled, SettingKey<String> records, SettingKey<Integer> clear) { }
    public static Keys keys(String id) {
        return switch (id) {
            case LIKE_ID -> new Keys(LIKE_ENABLED, LIKE_ENTRIES, LIKE_CLEAR_REQUEST);
            case COMMENT_ID -> new Keys(COMMENT_ENABLED, COMMENT_ENTRIES, COMMENT_CLEAR_REQUEST);
            case FORWARD_ID -> new Keys(FORWARD_ENABLED, FORWARD_IDS, FORWARD_CLEAR_REQUEST);
            default -> throw new IllegalArgumentException("Unknown moments feature");
        };
    }
    public static boolean owns(String id) {
        return LIKE_ID.equals(id) || COMMENT_ID.equals(id) || FORWARD_ID.equals(id);
    }
    public static String menuText(String value, String fallback) {
        String cleaned = value == null ? "" : value.replace("[N]", "").trim();
        return cleaned.isBlank() ? fallback : cleaned;
    }
    private SnsFakeSettings() { }
}
