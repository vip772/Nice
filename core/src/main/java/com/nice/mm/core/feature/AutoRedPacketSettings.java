package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Pending schema: register together with the real installer and routes, never a placeholder. */
public final class AutoRedPacketSettings {
    public static final String ID = "auto_redpacket";
    public static final String ROUTE = "auto-redpacket";
    public static final SettingKey<String> PRESENT = new SettingKey<>(ID + ".present", ID,
            String.class, "", 1, BackupPolicy.INCLUDE, value -> value.length() <= 4096);
    public static final SettingKey<String> RUNTIME_PRESENT = new SettingKey<>(ID + ".runtime_present", ID,
            String.class, "", 1, BackupPolicy.EXCLUDE_EPHEMERAL, value -> value.length() <= 4096);
    public static final Map<String, SettingKey<?>> BY_SOURCE_KEY;
    public static final List<SettingKey<?>> ALL_SETTINGS;
    public static final SettingKey<Boolean> ENABLED;
    static {
        Map<String, SettingKey<?>> keys = new LinkedHashMap<>();
        define(keys, "hb_auto_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "hb_skip_private", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "hb_skip_self", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "hb_auto_close", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "hb_grab_mode", Integer.class, 1, BackupPolicy.INCLUDE);
        define(keys, "hb_auto_mode", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "hb_auto_whitelist", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_auto_blacklist", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_auto_delay_mode", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "hb_auto_delay_value", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "hb_auto_delay_unit", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "hb_auto_delay_random_min", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "hb_auto_delay_random_max", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "hb_kw_mode", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "hb_keywords", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_block_new_group_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "hb_block_new_group_known", String.class, "", BackupPolicy.EXCLUDE_EPHEMERAL);
        define(keys, "hb_log_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "hb_check_times", Integer.class, 10, BackupPolicy.INCLUDE);
        define(keys, "hb_wish_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "hb_wish_text", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_wish_random", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "hb_wish_templates", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_stats_count", Integer.class, 0, BackupPolicy.EXCLUDE_EPHEMERAL);
        define(keys, "hb_stats_amount", Integer.class, 0, BackupPolicy.EXCLUDE_EPHEMERAL);
        define(keys, "hb_stats_failed", Integer.class, 0, BackupPolicy.EXCLUDE_EPHEMERAL);
        define(keys, "hb_stats_day", String.class, "", BackupPolicy.EXCLUDE_EPHEMERAL);
        define(keys, "hb_stats_today_amount", Integer.class, 0, BackupPolicy.EXCLUDE_EPHEMERAL);
        define(keys, "hb_stats_today", Integer.class, 0, BackupPolicy.EXCLUDE_EPHEMERAL);
        define(keys, "hb_notify_system_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "hb_notify_toast_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "hb_notify_text", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_notify_title", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_notify_toast_text", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_notify_sound_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "hb_notify_sound_mode", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "hb_notify_vibrate_mode", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "hb_notify_vibrate_pattern", String.class, "0,180,80,180", BackupPolicy.INCLUDE);
        define(keys, "hb_notify_vibrate_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "hb_notify_sound_uri", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_time_format", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_notify_failed_system_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "hb_notify_failed_toast_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "hb_notify_failed_text", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_notify_failed_title", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_notify_failed_toast_text", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_reply_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "hb_reply_text", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_reply_random", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "hb_reply_templates", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_reply_custom_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "hb_reply_delay_value", Integer.class, 1, BackupPolicy.INCLUDE);
        define(keys, "hb_reply_delay_unit", Integer.class, 1, BackupPolicy.INCLUDE);
        define(keys, "hb_reply_type", Integer.class, 1, BackupPolicy.INCLUDE);
        define(keys, "hb_reply_media_paths", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_reply_media_delay", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "hb_reply_items_v1", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_reply_group_items_v1", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_rule_templates_v1", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_rule_bindings_v1", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "hb_rule_default_template_id", String.class, "", BackupPolicy.INCLUDE);
        BY_SOURCE_KEY = java.util.Collections.unmodifiableMap(keys);
        ArrayList<SettingKey<?>> settings = new ArrayList<>(keys.values());
        settings.add(PRESENT);
        settings.add(RUNTIME_PRESENT);
        ALL_SETTINGS = List.copyOf(settings);
        ENABLED = booleanKey("hb_auto_enable");
    }
    private AutoRedPacketSettings() { }
    private static <T> void define(Map<String, SettingKey<?>> keys, String name, Class<T> type,
                                   T defaults, BackupPolicy policy) {
        keys.put(name, new SettingKey<>(ID + "." + name, ID, type, defaults, 1, policy,
                value -> valid(name, value)));
    }
    public static boolean valid(String name, Object value) {
        if (name.equals("hb_notify_vibrate_pattern")) return value instanceof String text && PaymentVibrationPattern.valid(text);
        if (value instanceof String text) {
            int limit = name.endsWith("_v1") ? 262144 :
                    (name.contains("list") || name.equals("hb_block_new_group_known") || name.endsWith("_media_paths")) ? 65536 : 4096;
            return text.length() <= limit && text.indexOf(0) < 0;
        }
        if (!(value instanceof Integer number)) return true;
        if (name.startsWith("hb_stats_")) return true;
        if (name.equals("hb_reply_type")) return number >= 0 && number <= 9;
        if (name.equals("hb_grab_mode")) return number >= 0 && number <= 1;
        if (name.equals("hb_auto_mode") || name.equals("hb_kw_mode")) return number >= 0 && number <= 2;
        if (name.equals("hb_auto_delay_mode")) return number >= 0 && number <= 2;
        if (name.endsWith("_unit") || name.equals("hb_notify_sound_mode") || name.equals("hb_notify_vibrate_mode"))
            return number >= 0 && number <= 1;
        if (name.equals("hb_check_times")) return number >= 1 && number <= 100;
        return number >= 0 && number <= 86400000;
    }
    @SuppressWarnings("unchecked")
    private static SettingKey<Boolean> booleanKey(String sourceKey) {
        return (SettingKey<Boolean>) BY_SOURCE_KEY.get(sourceKey);
    }
    private static TreeSet<String> present(Map<String, ?> values) {
        TreeSet<String> result = new TreeSet<>();
        readPresence(values.get(PRESENT.id()), BackupPolicy.INCLUDE, result);
        readPresence(values.get(RUNTIME_PRESENT.id()), BackupPolicy.EXCLUDE_EPHEMERAL, result);
        return result;
    }
    private static void readPresence(Object raw, BackupPolicy policy, TreeSet<String> result) {
        if (raw == null) return;
        if (!(raw instanceof String text)) throw new IllegalArgumentException("Invalid payment presence");
        if (text.isEmpty()) return;
        for (String key : text.split(",", -1)) {
            SettingKey<?> definition = BY_SOURCE_KEY.get(key);
            if (definition == null || definition.backupPolicy() != policy)
                throw new IllegalArgumentException("Invalid payment presence key");
            result.add(key);
        }
    }
    /** Return one atomic config patch; the caller must use unified persistence/IPC. */
    public static Map<String, Object> patch(Map<String, ?> current, Map<String, ?> changes) {
        TreeSet<String> present = present(current);
        Map<String, Object> patch = new LinkedHashMap<>();
        for (Map.Entry<String, ?> change : changes.entrySet()) {
            SettingKey<?> key = BY_SOURCE_KEY.get(change.getKey());
            if (key == null || !key.accepts(change.getValue()))
                throw new IllegalArgumentException("Invalid payment setting");
            patch.put(key.id(), change.getValue());
            present.add(change.getKey());
        }
        patch.put(PRESENT.id(), String.join(",", present.stream()
                .filter(key -> BY_SOURCE_KEY.get(key).backupPolicy() == BackupPolicy.INCLUDE).toList()));
        patch.put(RUNTIME_PRESENT.id(), String.join(",", present.stream()
                .filter(key -> BY_SOURCE_KEY.get(key).backupPolicy() != BackupPolicy.INCLUDE).toList()));
        return Map.copyOf(patch);
    }
    public static PaymentSettingSnapshot snapshot(Map<String, ?> values) {
        Map<String, Object> source = new LinkedHashMap<>();
        for (Map.Entry<String, SettingKey<?>> entry : BY_SOURCE_KEY.entrySet()) {
            Object value = values.get(entry.getValue().id());
            if (value != null) {
                if (!entry.getValue().accepts(value)) throw new IllegalArgumentException("Invalid payment snapshot");
                source.put(entry.getKey(), value);
            }
        }
        TreeSet<String> present = present(values);
        // The master switch has an unconditional false default; dependent source fallbacks do not.
        if (source.containsKey("hb_auto_enable")) present.add("hb_auto_enable");
        return new PaymentSettingSnapshot(source, present);
    }
    public static PaymentSettingSnapshot snapshot(FeatureContext context) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (SettingKey<?> key : ALL_SETTINGS) values.put(key.id(), context.setting(key));
        return snapshot(values);
    }
}
