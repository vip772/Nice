package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Portable configuration for the independently owned pinned group bar. */
public final class PinnedGroupSettings {
    public static final String ID = "pinned_groups";
    public static final String ROUTE = "pinned-groups";
    public static final String TITLE = "置顶分组";
    public static final int MAX_GROUPS_CHARS = 256 * 1024;

    public static final SettingKey<Boolean> ENABLED =
            key("enable", Boolean.class, false, value -> true);
    public static final SettingKey<Integer> STYLE =
            key("style", Integer.class, 0, value -> value >= 0 && value <= 1);
    public static final SettingKey<Integer> TRANSPARENCY =
            key("transparency", Integer.class, 0, value -> value >= 0 && value <= 100);
    // JSON shape and member limits are validated by the unified configuration store.
    public static final SettingKey<String> GROUPS =
            key("groups", String.class, "[]", value -> value.length() <= MAX_GROUPS_CHARS);
    public static final SettingKey<Integer> NEXT_NUMBER =
            key("next_number", Integer.class, 1, value -> value > 0);
    public static final List<SettingKey<?>> ALL_SETTINGS =
            List.of(ENABLED, STYLE, TRANSPARENCY, GROUPS, NEXT_NUMBER);
    public static final Map<String, SettingKey<?>> BY_SOURCE_KEY;

    static {
        var keys = new LinkedHashMap<String, SettingKey<?>>();
        for (var key : ALL_SETTINGS) keys.put(key.id().substring(ID.length() + 1), key);
        BY_SOURCE_KEY = Map.copyOf(keys);
    }

    private static <T> SettingKey<T> key(
            String source, Class<T> type, T defaultValue, Predicate<T> validator) {
        return new SettingKey<>(ID + "." + source, ID, type, defaultValue, 1,
                BackupPolicy.INCLUDE, validator);
    }

    private PinnedGroupSettings() { }
}
