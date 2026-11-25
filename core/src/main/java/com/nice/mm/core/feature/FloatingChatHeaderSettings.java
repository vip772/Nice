package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Independently owned settings for the floating chat header. */
public final class FloatingChatHeaderSettings {
    public static final String ID = "floating_chat_header";
    public static final String TITLE = "悬浮标题栏";
    public static final String ROUTE = "floating-extension/header";

    public static final SettingKey<Boolean> ENABLED = bool("enabled", false);
    public static final SettingKey<Integer> CORNER_RADIUS = integer("corner_radius", 24, 0, 32);
    public static final SettingKey<Integer> SIDE_MARGIN = integer("side_margin", 12, 0, 32);
    public static final SettingKey<Integer> TOP_GAP = integer("top_gap", 4, 0, 24);
    public static final SettingKey<Integer> CARD_GAP = integer("card_gap", 8, 0, 24);
    public static final SettingKey<Integer> ELEVATION = integer("elevation", 4, 0, 16);
    public static final SettingKey<Integer> COMPONENT_GAP = integer("component_gap", 8, 0, 24);
    public static final SettingKey<String> LAYOUT_STYLE = key("layout_style", String.class, "INTEGRATED",
            value -> "INTEGRATED".equals(value) || "SEPARATED".equals(value));

    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(
            ENABLED, CORNER_RADIUS, SIDE_MARGIN, TOP_GAP, CARD_GAP, ELEVATION, COMPONENT_GAP, LAYOUT_STYLE);

    private static SettingKey<Boolean> bool(String name, boolean value) {
        return key(name, Boolean.class, value, ignored -> true);
    }

    private static SettingKey<Integer> integer(String name, int value, int min, int max) {
        return key(name, Integer.class, value, number -> number >= min && number <= max);
    }

    private static <T> SettingKey<T> key(String name, Class<T> type, T value,
                                         java.util.function.Predicate<T> validator) {
        return new SettingKey<>(ID + "." + name, ID, type, value, 1, BackupPolicy.INCLUDE, validator);
    }

    private FloatingChatHeaderSettings() { }
}
