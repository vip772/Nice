package com.nice.mm.core.feature;

import com.nice.mm.core.config.*;

import java.util.*;

/** Portable, independently owned configuration for 四页沉浸. */
public final class ImmersiveSettings {
    public static final String ID = "four_page_immersive",
            ROUTE = "four-page-immersive",
            TITLE = "四页沉浸";
    private static final List<SettingKey<?>> KEYS = new ArrayList<>();
    public static final SettingKey<Boolean> ENABLE = key("enable", Boolean.class, false, v -> true);
    public static final SettingKey<String> CHAT =
            key(
                    "chat",
                    String.class,
                    "",
                    v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<String> CHAT_OPACITY =
            key("chat_opacity", String.class, "0.72", v -> finite(v, 0.1f, 1f));
    public static final SettingKey<String> WECHAT =
            key(
                    "wechat",
                    String.class,
                    "",
                    v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<String> WECHAT_OPACITY =
            key("wechat_opacity", String.class, "0.72", v -> finite(v, 0.1f, 1f));
    public static final SettingKey<String> CONTACTS =
            key(
                    "contacts",
                    String.class,
                    "",
                    v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<String> CONTACTS_OPACITY =
            key("contacts_opacity", String.class, "0.72", v -> finite(v, 0.1f, 1f));
    public static final SettingKey<String> DISCOVER =
            key(
                    "discover",
                    String.class,
                    "",
                    v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<String> DISCOVER_OPACITY =
            key("discover_opacity", String.class, "0.72", v -> finite(v, 0.1f, 1f));
    public static final SettingKey<String> ME =
            key(
                    "me",
                    String.class,
                    "",
                    v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<String> ME_OPACITY =
            key("me_opacity", String.class, "0.72", v -> finite(v, 0.1f, 1f));
    public static final List<SettingKey<?>> ALL_SETTINGS = List.copyOf(KEYS);
    public static final Map<String, SettingKey<?>> BY_SOURCE_KEY;

    static {
        var map = new LinkedHashMap<String, SettingKey<?>>();
        for (var key : KEYS) map.put(key.id().substring(ID.length() + 1), key);
        BY_SOURCE_KEY = Map.copyOf(map);
    }

    private static <T> SettingKey<T> key(
            String name, Class<T> type, T value, java.util.function.Predicate<T> validator) {
        var key =
                new SettingKey<>(
                        ID + "." + name, ID, type, value, 1, BackupPolicy.INCLUDE, validator);
        KEYS.add(key);
        return key;
    }

    private static boolean finite(String text, float low, float high) {
        try {
            float value = Float.parseFloat(text);
            return Float.isFinite(value) && value >= low && value <= high;
        } catch (NumberFormatException failure) {
            return false;
        }
    }

    private ImmersiveSettings() {}
}
