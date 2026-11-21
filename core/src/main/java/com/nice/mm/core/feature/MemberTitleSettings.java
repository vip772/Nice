package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import com.nice.mm.core.membertitle.MemberTitleEntries;
import com.nice.mm.core.membertitle.MemberTitleModel;
import java.util.List;
import java.util.function.Predicate;

/** Backed-up settings for the independently owned group member title feature. */
public final class MemberTitleSettings {
    public static final String ID = "member_title";
    public static final String TITLE = "群员头衔";
    public static final String ROUTE = "member_title";

    public static final SettingKey<Boolean> ENABLED = key("enable", Boolean.class, false, value -> true);
    public static final SettingKey<Boolean> SHOW_MEMBER = key("show_member", Boolean.class, true, value -> true);
    public static final SettingKey<String> OWNER_TITLE = title("owner_title", "群主");
    public static final SettingKey<String> ADMIN_TITLE = title("admin_title", "管理员");
    public static final SettingKey<String> MEMBER_TITLE = title("member_title", "群员");
    public static final SettingKey<String> OWNER_COLOR = color("owner_color", "#F59E0B");
    public static final SettingKey<String> ADMIN_COLOR = color("admin_color", "#22C55E");
    public static final SettingKey<String> MEMBER_COLOR = color("member_color", "#64748B");
    public static final SettingKey<String> CUSTOM_COLOR = color("custom_color", "#2563EB");
    public static final SettingKey<String> OWNER_TEXT_COLOR = color("owner_text_color", "#FFFFFF");
    public static final SettingKey<String> ADMIN_TEXT_COLOR = color("admin_text_color", "#FFFFFF");
    public static final SettingKey<String> MEMBER_TEXT_COLOR = color("member_text_color", "#FFFFFF");
    public static final SettingKey<String> CUSTOM_TEXT_COLOR = color("custom_text_color", "#FFFFFF");
    public static final SettingKey<String> CUSTOM_ENTRIES = key("custom_entries", String.class, "",
            MemberTitleEntries::isValidEncoding);

    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, SHOW_MEMBER,
            OWNER_TITLE, ADMIN_TITLE, MEMBER_TITLE, OWNER_COLOR, ADMIN_COLOR, MEMBER_COLOR,
            CUSTOM_COLOR, OWNER_TEXT_COLOR, ADMIN_TEXT_COLOR, MEMBER_TEXT_COLOR, CUSTOM_TEXT_COLOR,
            CUSTOM_ENTRIES);

    private static SettingKey<String> title(String name, String defaultValue) {
        return key(name, String.class, defaultValue, value -> !value.isEmpty()
                && value.length() <= MemberTitleModel.MAX_TITLE_LENGTH
                && value.equals(MemberTitleModel.cleanTitle(value)));
    }

    private static SettingKey<String> color(String name, String defaultValue) {
        return key(name, String.class, defaultValue, value -> !value.isEmpty()
                && value.length() <= MemberTitleModel.MAX_COLOR_LENGTH
                && value.equals(MemberTitleModel.cleanColorSpec(value)));
    }

    private static <T> SettingKey<T> key(String name, Class<T> type, T defaultValue, Predicate<T> validator) {
        return new SettingKey<>(ID + "." + name, ID, type, defaultValue, 1, BackupPolicy.INCLUDE, validator);
    }

    private MemberTitleSettings() { }
}
