package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Independently owned settings for the floating chat composer. */
public final class FloatingChatFooterSettings {
    public static final String ID = "floating_chat_footer";
    public static final String TITLE = "悬浮输入框";
    public static final String ROUTE = "floating-extension/footer";

    public static final SettingKey<Boolean> ENABLED = bool("enabled", false);
    public static final SettingKey<Boolean> PANEL_ABOVE = bool("panel_above", true);
    public static final SettingKey<Integer> CORNER_RADIUS = integer("corner_radius", 24, 0, 32);
    public static final SettingKey<Integer> SIDE_MARGIN = integer("side_margin", 12, 0, 32);
    public static final SettingKey<Integer> BOTTOM_GAP = integer("bottom_gap", 8, 0, 24);
    public static final SettingKey<Integer> ELEVATION = integer("elevation", 4, 0, 16);

    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(
            ENABLED, PANEL_ABOVE, CORNER_RADIUS, SIDE_MARGIN, BOTTOM_GAP, ELEVATION);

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

    private FloatingChatFooterSettings() { }
}
