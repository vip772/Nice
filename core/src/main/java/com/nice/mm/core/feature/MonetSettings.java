package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Independently owned, restorable settings for WeChat dynamic colour. */
public final class MonetSettings {
    public static final String ID = "monet_color";
    public static final String TITLE = "莫奈取色";
    public static final String ROUTE = "monet_color";
    public static final String SYSTEM = "SYSTEM", CUSTOM = "CUSTOM";
    public static final String AUTO = "AUTO", LIGHT = "LIGHT", DARK = "DARK";
    public static final String DEFAULT_SEED = "#6750A4";
    private static final Pattern SEED_PATTERN = Pattern.compile("#[0-9a-fA-F]{6}");

    public static final SettingKey<Boolean> ENABLED = bool("enabled", false);
    public static final SettingKey<String> SOURCE = key("source", String.class, SYSTEM,
            value -> SYSTEM.equals(value) || CUSTOM.equals(value));
    public static final SettingKey<String> SEED = key("seed", String.class, DEFAULT_SEED,
            MonetSettings::validSeed);
    public static final SettingKey<String> MODE = key("mode", String.class, AUTO,
            value -> AUTO.equals(value) || LIGHT.equals(value) || DARK.equals(value));
    public static final SettingKey<Boolean> SURFACES = bool("surfaces", true);
    public static final SettingKey<Boolean> ACCENTS = bool("accents", true);
    public static final SettingKey<Boolean> TEXT = bool("text", true);
    public static final SettingKey<Boolean> BUBBLES = bool("bubbles", true);
    public static final SettingKey<Boolean> SYSTEM_BARS = bool("system_bars", true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(
            ENABLED, SOURCE, SEED, MODE, SURFACES, ACCENTS, TEXT, BUBBLES, SYSTEM_BARS);

    private static SettingKey<Boolean> bool(String name, boolean defaultValue) {
        return key(name, Boolean.class, defaultValue, value -> true);
    }

    private static <T> SettingKey<T> key(String name, Class<T> type, T defaultValue,
                                        java.util.function.Predicate<T> validator) {
        return new SettingKey<>(ID + "." + name, ID, type, defaultValue, 1,
                BackupPolicy.INCLUDE, validator);
    }

    public static boolean validSeed(String value) {
        return value != null && SEED_PATTERN.matcher(value).matches();
    }

    /** Includes the default-off switch; apply atomically through the existing settings writer. */
    public static Map<SettingKey<?>, Object> defaults() {
        Map<SettingKey<?>, Object> defaults = new LinkedHashMap<>();
        for (SettingKey<?> key : ALL_SETTINGS) defaults.put(key, key.defaultValue());
        return java.util.Collections.unmodifiableMap(defaults);
    }

    private MonetSettings() { }
}
