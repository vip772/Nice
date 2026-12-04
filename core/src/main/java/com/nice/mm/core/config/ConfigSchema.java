package com.nice.mm.core.config;

import java.util.*;
import java.util.regex.Pattern;

/** Single registry used by persistence, IPC and backup. New settings cannot omit a policy. */
public final class ConfigSchema {
    /** Registration ceiling only; serialized configurations retain the independent 1 MiB limit. */
    public static final int MAX_SETTINGS = 8192;
    private static final Pattern SETTING_ID = Pattern.compile("[a-z][a-z0-9_.]{0,79}");
    public static final SettingKey<Boolean> LOGGING_ENABLED = new SettingKey<>(
            "diagnostics.logging_enabled", "diagnostics", Boolean.class, false, 1,
            BackupPolicy.INCLUDE, value -> true);
    private final Map<String,SettingKey<?>> keys;
    public ConfigSchema(Collection<SettingKey<?>> definitions) {
        Map<String,SettingKey<?>> registered=new TreeMap<>();
        for (SettingKey<?> key:definitions) {
            if (!SETTING_ID.matcher(key.id()).matches() ||
                !(key.type()==Boolean.class || key.type()==Integer.class || key.type()==String.class) ||
                registered.put(key.id(),key)!=null) throw new IllegalArgumentException("Invalid or duplicate setting");
        }
        if (registered.size()>MAX_SETTINGS) throw new IllegalArgumentException("Too many settings");
        keys=Collections.unmodifiableMap(registered);
    }
    public static ConfigSchema standard() { return com.nice.mm.core.feature.FeatureDefinitions.schema(com.nice.mm.core.feature.FeatureDefinitions.all()); }
    /** Explicit compatibility schema, never used to activate removed settings. */
    public static ConfigSchema legacy() {
        return new ConfigSchema(Arrays.asList(
            new SettingKey<>("module.enabled", "retired", Boolean.class, false, 1, BackupPolicy.INCLUDE, v -> true),
            new SettingKey<>("module.safe_mode", "retired", Boolean.class, true, 1, BackupPolicy.INCLUDE, v -> true),
            new SettingKey<>("keep_screen_on.enabled", "retired", Boolean.class, false, 1, BackupPolicy.INCLUDE, v -> true)));
    }
    public Collection<SettingKey<?>> keys() { return keys.values(); }
    /** Match the complete registered definition, not merely a setting with the same ID. */
    public boolean contains(SettingKey<?> key) {
        return key != null && key.equals(keys.get(key.id()));
    }
    private Map<String,Object> mutableDefaults() {
        Map<String,Object> result=new TreeMap<>();
        for (SettingKey<?> key:keys.values()) result.put(key.id(),key.defaultValue());
        return result;
    }
    public Map<String,Object> defaults() {
        return Collections.unmodifiableMap(mutableDefaults());
    }
    public Map<String,Object> validate(Map<String,?> input) {
        Map<String,Object> result=mutableDefaults();
        for (Map.Entry<String,?> item:input.entrySet()) {
            SettingKey<?> key=keys.get(item.getKey());
            Object value=item.getValue();
            if (key==null || !key.accepts(value))
                throw new IllegalArgumentException("Invalid setting: "+item.getKey());
            result.put(item.getKey(),value);
        }
        return Collections.unmodifiableMap(result);
    }
}