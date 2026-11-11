package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Independent automatic transfer configuration; source absence is preserved for group reply inheritance. */
public final class AutoTransferSettings {
    public static final String ID = "auto_transfer";
    public static final String ROUTE = "auto-transfer";
    public static final SettingKey<String> PRESENT = new SettingKey<>(ID + ".present", ID,
            String.class, "", 1, BackupPolicy.INCLUDE, value -> value.length() <= 4096);
    public static final SettingKey<String> RUNTIME_PRESENT = new SettingKey<>(ID + ".runtime_present", ID,
            String.class, "", 1, BackupPolicy.EXCLUDE_EPHEMERAL, value -> value.length() <= 4096);
    public static final Map<String, SettingKey<?>> BY_SOURCE_KEY;
    public static final List<SettingKey<?>> ALL_SETTINGS;
    public static final SettingKey<Boolean> ENABLED;
    static {
        Map<String, SettingKey<?>> keys = new LinkedHashMap<>();
        define(keys, "transfer_auto_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "transfer_refund_rejected", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "transfer_amount_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "transfer_reply_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "transfer_quiet_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "transfer_notify_system_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "transfer_notify_toast_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "transfer_notify_sound_enable", Boolean.class, false, BackupPolicy.INCLUDE);
        define(keys, "transfer_mode", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "transfer_delay_ms", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "transfer_delay_mode", Integer.class, 2, BackupPolicy.INCLUDE);
        define(keys, "transfer_delay_random_min", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "transfer_delay_random_max", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "transfer_amount_cond", Integer.class, 1, BackupPolicy.INCLUDE);
        define(keys, "transfer_amount_action", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "transfer_keyword_mode", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "transfer_quiet_start_second", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "transfer_quiet_end_second", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "transfer_notify_sound_mode", Integer.class, 0, BackupPolicy.INCLUDE);
        define(keys, "transfer_whitelist", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "transfer_blacklist", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "transfer_receive_account", String.class, "default", BackupPolicy.INCLUDE);
        define(keys, "transfer_amount_value", String.class, "0", BackupPolicy.INCLUDE);
        define(keys, "transfer_keywords", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "transfer_reply_text", String.class, "谢谢老板", BackupPolicy.INCLUDE);
        define(keys, "transfer_reply_items_v1", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "transfer_reply_group_items_v1", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "transfer_notify_sound_uri", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "transfer_notify_text", String.class, "已收款 {amount} 元", BackupPolicy.INCLUDE);
        define(keys, "transfer_notify_toast_text", String.class, "已收款 {amount} 元", BackupPolicy.INCLUDE);
        define(keys, "transfer_time_format", String.class, "yyyy-MM-dd HH:mm:ss", BackupPolicy.INCLUDE);
        define(keys, "transfer_rule_templates_v1", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "transfer_rule_bindings_v1", String.class, "", BackupPolicy.INCLUDE);
        define(keys, "transfer_rule_default_template_id", String.class, "", BackupPolicy.INCLUDE);
        BY_SOURCE_KEY = java.util.Collections.unmodifiableMap(keys);
        ArrayList<SettingKey<?>> settings = new ArrayList<>(keys.values());
        settings.add(PRESENT);
        settings.add(RUNTIME_PRESENT);
        ALL_SETTINGS = List.copyOf(settings);
        ENABLED = booleanKey("transfer_auto_enable");
    }
    private AutoTransferSettings() { }
    private static <T> void define(Map<String, SettingKey<?>> keys, String name, Class<T> type,
                                   T defaults, BackupPolicy policy) {
        keys.put(name, new SettingKey<>(ID + "." + name, ID, type, defaults, 1, policy,
                value -> valid(name, value)));
    }
    public static boolean valid(String name, Object value) {
        if (value instanceof String text) {
            int limit = name.endsWith("_v1") ? 262144 : name.contains("list") ? 65536 : 4096;
            if (text.length() > limit || text.indexOf(0) >= 0) return false;
            if (name.equals("transfer_time_format")) {
                try { new java.text.SimpleDateFormat(text, java.util.Locale.ROOT); }
                catch (IllegalArgumentException invalid) { return false; }
            }
            return true;
        }
        if (!(value instanceof Integer number)) return true;
        if (name.equals("transfer_amount_cond") || name.equals("transfer_mode") ||
                name.equals("transfer_delay_mode") || name.equals("transfer_keyword_mode")) return number >= 0 && number <= 2;
        if (name.equals("transfer_amount_action") || name.equals("transfer_notify_sound_mode")) return number >= 0 && number <= 1;
        return number >= 0 && number <= (name.contains("_second") ? 86399 : 86400000);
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
    public static java.util.Map<String, Object> snapshot(Map<String, ?> values) {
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
        if (source.containsKey("transfer_auto_enable")) present.add("transfer_auto_enable");
        source.keySet().retainAll(present);
        return java.util.Map.copyOf(source);
    }
    public static java.util.Map<String, Object> snapshot(FeatureContext context) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (SettingKey<?> key : ALL_SETTINGS) values.put(key.id(), context.setting(key));
        return snapshot(values);
    }
}
