package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import com.nice.mm.core.membertitle.MemberTitleModel;
import java.util.List;

/** Independent group-chat real-name suffix settings; never aliases profile_extension.real_name. */
public final class GroupRealNameTailSettings {
    public static final String ID = "real_name_tail";
    public static final String TITLE = "实名尾字";
    public static final String ROUTE = "group-real-name-tail";

    public static final SettingKey<Boolean> ENABLED = flag("enable", false);
    public static final SettingKey<Boolean> MESSAGE_QUERY = flag("message_query", true);
    public static final SettingKey<Boolean> VISIBLE_QUERY = flag("visible_query", true);
    public static final SettingKey<Boolean> GLOBAL_PREFIX_ENABLED = flag("global_prefix_enable", false);
    public static final SettingKey<Boolean> SHOW_GENDER = flag("show_gender", false);
    public static final SettingKey<Boolean> SHOW_REGION = flag("show_region", false);

    public static final SettingKey<String> GLOBAL_PREFIX = text("global_prefix", "", 8);
    public static final SettingKey<String> GENDER_MALE_TEXT = text("gender_male_text", "男", 12);
    public static final SettingKey<String> GENDER_FEMALE_TEXT = text("gender_female_text", "女", 12);
    public static final SettingKey<String> GENDER_UNKNOWN_TEXT = text("gender_unknown_text", "", 12);
    public static final SettingKey<String> TAIL_COLOR = color("tail_color");
    public static final SettingKey<String> BRACKET_COLOR = color("bracket_color");
    public static final SettingKey<String> GENDER_COLOR = color("gender_color");
    public static final SettingKey<String> REGION_COLOR = color("region_color");

    public static final SettingKey<Integer> TAIL_WEIGHT = weight("tail_weight");
    public static final SettingKey<Integer> BRACKET_WEIGHT = weight("bracket_weight");
    public static final SettingKey<Integer> GENDER_WEIGHT = weight("gender_weight");
    public static final SettingKey<Integer> REGION_WEIGHT = weight("region_weight");

    public static final List<SettingKey<Boolean>> ACTIVATION_SWITCHES = List.of(ENABLED);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(
            ENABLED, MESSAGE_QUERY, VISIBLE_QUERY, GLOBAL_PREFIX_ENABLED, SHOW_GENDER, SHOW_REGION,
            GLOBAL_PREFIX, GENDER_MALE_TEXT, GENDER_FEMALE_TEXT, GENDER_UNKNOWN_TEXT,
            TAIL_COLOR, BRACKET_COLOR, GENDER_COLOR, REGION_COLOR,
            TAIL_WEIGHT, BRACKET_WEIGHT, GENDER_WEIGHT, REGION_WEIGHT);

    private GroupRealNameTailSettings() { }

    private static SettingKey<Boolean> flag(String name, boolean initial) {
        return new SettingKey<>(ID + "." + name, ID, Boolean.class, initial, 1,
                BackupPolicy.INCLUDE, value -> true);
    }

    private static SettingKey<String> text(String name, String initial, int max) {
        return new SettingKey<>(ID + "." + name, ID, String.class, initial, 1,
                BackupPolicy.INCLUDE, value -> value.length() <= max
                        && value.equals(cleanText(value, max)));
    }

    private static SettingKey<String> color(String name) {
        return new SettingKey<>(ID + "." + name, ID, String.class, "", 1,
                BackupPolicy.INCLUDE, value -> value.isEmpty() || value.length() <= 19
                        && value.equals(MemberTitleModel.cleanColorSpec(value)));
    }

    private static SettingKey<Integer> weight(String name) {
        return new SettingKey<>(ID + "." + name, ID, Integer.class, 400, 1,
                BackupPolicy.INCLUDE, GroupRealNameTailSettings::isCleanWeight);
    }

    /** Source Kotlin trim/replace/take order, including Unicode spaces and UTF-16 limits. */
    public static String cleanText(String value, int max) {
        String input = MemberTitleModel.trimWhitespace(value == null ? "" : value)
                .replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
        return input.substring(0, Math.min(max, input.length()));
    }

    public static String cleanColor(String value) {
        return MemberTitleModel.cleanColorSpec(value == null ? "" : value);
    }

    public static boolean isCleanWeight(Integer value) {
        return value != null && value >= 100 && value <= 900 && value % 100 == 0;
    }

    public static int cleanWeight(int value) {
        return ((Math.max(100, Math.min(900, value)) + 50) / 100) * 100;
    }
}
