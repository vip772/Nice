package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.FeatureCatalog;
import java.util.*;

/** Synthetic features verify future integration without registering unavailable production entries. */
public final class FeatureSelectionChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        List<SettingKey<?>> keys = new ArrayList<>();
        List<FeatureCatalog.Entry> entries = new ArrayList<>();
        Map<String, Object> configured = new HashMap<>();
        keys.add(ConfigSchema.LOGGING_ENABLED);
        configured.put(ConfigSchema.LOGGING_ENABLED.id(), true);
        for (int i = 0; i < 6; i++) {
            String id = "feature" + i;
            SettingKey<Boolean> enabled = new SettingKey<>(id + ".enabled", id, Boolean.class,
                    false, 1, BackupPolicy.INCLUDE, value -> true);
            keys.add(enabled);
            entries.add(new FeatureCatalog.Entry(id, "功能" + i, "", "route" + i, enabled));
            configured.put(enabled.id(), i < 5);
        }
        SettingKey<String> text = new SettingKey<>("feature0.text", "feature0", String.class,
                "", 1, BackupPolicy.INCLUDE, value -> true);
        SettingKey<Integer> amount = new SettingKey<>("feature0.amount", "feature0", Integer.class,
                0, 1, BackupPolicy.INCLUDE, value -> value >= 0);
        keys.add(text); keys.add(amount);
        configured.put(text.id(), "自定义内容\n规则名单"); configured.put(amount.id(), 42);
        ConfigSchema schema = new ConfigSchema(keys);
        check(FeatureCatalog.enabled(entries, schema, Map.of()).isEmpty());
        List<FeatureCatalog.Entry> selected = FeatureCatalog.enabled(entries, schema, configured);
        check(selected.size() == 5 && selected.get(0).id().equals("feature0"));
        byte[] backup = ConfigCodec.encode(schema, configured, true);
        Map<String, Object> restored = ConfigCodec.decode(schema, backup, true);
        check(restored.equals(schema.validate(configured)));
        check(FeatureCatalog.enabled(entries, schema, restored).equals(selected));
        configured.put("feature1.enabled", false);
        check(FeatureCatalog.enabled(entries, schema, configured).size() == 4);
        configured.put("feature5.enabled", true);
        check(FeatureCatalog.enabled(entries, schema, configured).size() == 5);
        boolean rejected = false;
        try { FeatureCatalog.enabled(List.of(entries.get(0), entries.get(0)), schema, configured); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected);
        check(FeatureCatalog.enabled(ConfigSchema.standard(), Map.of(ConfigSchema.LOGGING_ENABLED.id(), true)).stream()
                .map(FeatureCatalog.Entry::id).toList().equals(List.of(com.nice.mm.core.feature.QuickSettingsSettings.ID)));
        System.out.println("PASS: enabled feature counts 0/5/4, logging exclusion, duplicate rejection, complete scalar configuration backup round-trip");
    }
}