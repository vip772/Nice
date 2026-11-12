package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;

import java.util.List;
import java.util.Locale;

/** Independent profile rows. Defaults and normalization follow pl/dev profileid settings. */
public final class ProfileExtensionSettings {
    public static final String ID = "profile_extension";
    public static final String ROUTE = "profile-extension";
    public static final String DEFAULT_PREFIX = "可能是个";
    public static final String TWO_COLORS = "#FF000000,#FF000000";
    public static final String THREE_COLORS = "#FF000000,#FF000000,#FF000000";
    public static final SettingKey<Boolean> SHOW_ID = flag("show_id");
    public static final SettingKey<Boolean> ADD_TIME = flag("add_time");
    public static final SettingKey<Boolean> REAL_NAME = flag("real_name");
    public static final SettingKey<Boolean> JOIN_TIME = flag("join_time");
    public static final SettingKey<Boolean> INVITER = flag("inviter");
    public static final SettingKey<String> ADD_COLOR = color("add_color", TWO_COLORS, 2);
    public static final SettingKey<String> REAL_COLOR = color("real_color", THREE_COLORS, 3);
    public static final SettingKey<String> JOIN_COLOR = color("join_color", THREE_COLORS, 3);
    public static final SettingKey<String> INVITER_COLOR = color("inviter_color", THREE_COLORS, 3);
    public static final SettingKey<String> PREFIX =
            new SettingKey<>(
                    ID + ".prefix",
                    ID,
                    String.class,
                    DEFAULT_PREFIX,
                    1,
                    BackupPolicy.INCLUDE,
                    value -> value.length() <= 1024);
    public static final List<SettingKey<Boolean>> ACTIVATION_SWITCHES =
            List.of(SHOW_ID, ADD_TIME, REAL_NAME, JOIN_TIME, INVITER);
    public static final List<SettingKey<?>> ALL_SETTINGS =
            List.of(
                    SHOW_ID,
                    ADD_TIME,
                    REAL_NAME,
                    JOIN_TIME,
                    INVITER,
                    ADD_COLOR,
                    REAL_COLOR,
                    JOIN_COLOR,
                    INVITER_COLOR,
                    PREFIX);

    private ProfileExtensionSettings() {}

    private static SettingKey<Boolean> flag(String name) {
        return new SettingKey<>(
                ID + "." + name, ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    }

    private static SettingKey<String> color(String name, String defaults, int stops) {
        return new SettingKey<>(
                ID + "." + name,
                ID,
                String.class,
                defaults,
                1,
                BackupPolicy.INCLUDE,
                value ->
                        value.isEmpty()
                                || value.split(",", -1).length <= stops
                                        && java.util.Arrays.stream(value.split(",", -1))
                                                .allMatch(
                                                        s ->
                                                                s.matches(
                                                                        "#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")));
    }

    public static String cleanColor(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (!value.startsWith("#")) value = "#" + value;
        return value.matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")
                ? value.toUpperCase(Locale.ROOT)
                : "";
    }

    public static String cleanColorSpec(String raw, int stops) {
        var colors = new java.util.ArrayList<String>();
        for (String part : (raw == null ? "" : raw).split(",")) {
            String color = cleanColor(part);
            if (!color.isEmpty() && colors.size() < stops) colors.add(color);
        }
        if (stops == 2 && colors.size() == 2 && colors.get(0).equals(colors.get(1)))
            colors.remove(1);
        return String.join(",", colors);
    }

    public static String headerText(String masked, String prefix) {
        String value = masked == null ? "" : masked.trim();
        int last = value.isEmpty() ? -1 : value.codePointBefore(value.length());
        if (last < 0 || !Character.isLetter(last)) return "实名尾字：未知";
        String leading = prefix == null ? "" : prefix.trim();
        return "实名尾字："
                + (leading.isEmpty() ? DEFAULT_PREFIX : leading)
                + new String(Character.toChars(last));
    }
}
