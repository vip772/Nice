package com.nice.mm.core.config;

import java.util.*;

/** Single registry used by persistence, IPC and backup. New settings cannot omit a policy. */
public final class ConfigSchema {
    public static final SettingKey<Boolean> MODULE = new SettingKey<>("module.enabled","framework",Boolean.class,false,1,BackupPolicy.INCLUDE,v -> true);
    public static final SettingKey<Boolean> SAFE = new SettingKey<>("module.safe_mode","framework",Boolean.class,true,1,BackupPolicy.INCLUDE,v -> true);
    public static final SettingKey<Boolean> KEEP_SCREEN_ON = new SettingKey<>("keep_screen_on.enabled","keep_screen_on",Boolean.class,false,1,BackupPolicy.INCLUDE,v -> true);
    private final Map<String,SettingKey<?>> keys;
    public ConfigSchema(Collection<SettingKey<?>> definitions) {
        Map<String,SettingKey<?>> registered=new TreeMap<>();
        for (SettingKey<?> key:definitions) {
            if (!key.id().matches("[a-z][a-z0-9_.]{0,79}") ||
                !(key.type()==Boolean.class || key.type()==Integer.class || key.type()==String.class) ||
                registered.put(key.id(),key)!=null) throw new IllegalArgumentException("Invalid or duplicate setting");
        }
        if (registered.size()>256) throw new IllegalArgumentException("Too many settings");
        keys=Collections.unmodifiableMap(registered);
    }
    public static ConfigSchema standard() { return new ConfigSchema(Arrays.asList(MODULE,SAFE,KEEP_SCREEN_ON)); }
    public Collection<SettingKey<?>> keys() { return keys.values(); }
    public Map<String,Object> defaults() {
        Map<String,Object> result=new TreeMap<>();
        for (SettingKey<?> key:keys.values()) result.put(key.id(),key.defaultValue());
        return Collections.unmodifiableMap(result);
    }
    public Map<String,Object> validate(Map<String,?> input) {
        Map<String,Object> result=new TreeMap<>(defaults());
        for (Map.Entry<String,?> item:input.entrySet()) {
            SettingKey<?> key=keys.get(item.getKey());
            Object value=item.getValue();
            if (key==null || !key.accepts(value) || (value instanceof String && ((String)value).length()>4096))
                throw new IllegalArgumentException("Invalid setting: "+item.getKey());
            result.put(item.getKey(),value);
        }
        return Collections.unmodifiableMap(result);
    }
}