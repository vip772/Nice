package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.CustomBalanceSettings;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.FeatureDefinitions;
import java.util.HashMap;
import java.util.Map;

/** Public settings, activation and backup behavior; host display tests use the real installer. */
public final class CustomBalanceSettingChecks {
    private CustomBalanceSettingChecks() { }
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] arguments) throws Exception {
        check(CustomBalanceSettings.normalizeAmount("￥-1,234.565元").equals("1234.57"));
        check(CustomBalanceSettings.normalizeAmount(null).equals("0.00"));
        check(CustomBalanceSettings.normalizeAmount("bad").equals("0.00"));
        check(CustomBalanceSettings.resolveAmount("10.25", "￥100.50", "fixed").equals("10.25"));
        check(CustomBalanceSettings.resolveAmount("10.25", "￥100.50", "increase").equals("110.75"));
        check(CustomBalanceSettings.resolveAmount("10.25", "￥100.50", "decrease").equals("90.25"));
        check(CustomBalanceSettings.resolveAmount("1000", "100", "decrease").equals("0.00"));
        check(CustomBalanceSettings.resolveAmount("-2.005", "1.995", "increase").equals("4.01"));
        var definition = FeatureDefinitions.all().stream()
                .filter(value -> value.id().equals(CustomBalanceSettings.ID)).findFirst().orElseThrow();
        var schema = ConfigSchema.standard();
        var values = new HashMap<String, Object>(schema.defaults());
        check(!definition.enabledIn(values));
        check(CustomBalanceSettings.ALL_SETTINGS.stream().allMatch(key ->
                schema.keys().contains(key) && key.backupPolicy() == BackupPolicy.INCLUDE));
        values.put(CustomBalanceSettings.BALANCE_AMOUNT.id(), "1234.50");
        values.put(CustomBalanceSettings.LQT_AMOUNT.id(), "2345.60");
        values.put(CustomBalanceSettings.BUSINESS_AMOUNT.id(), "3456.70");
        values.put(CustomBalanceSettings.BALANCE_MODE.id(), "fixed");
        values.put(CustomBalanceSettings.LQT_MODE.id(), "increase");
        values.put(CustomBalanceSettings.BUSINESS_MODE.id(), "decrease");
        for (int mask = 0; mask < 8; mask++) {
            for (int bit = 0; bit < 3; bit++)
                values.put(CustomBalanceSettings.ACTIVATION_SWITCHES.get(bit).id(), (mask & (1 << bit)) != 0);
            check(definition.enabledIn(values) == (mask != 0));
            var enabled = FeatureCatalog.enabled(schema, values);
            check(enabled.size() == (mask == 0 ? 1 : 2));
            if (mask != 0) check(enabled.stream().anyMatch(entry -> entry.route().equals(CustomBalanceSettings.ROUTE)));
            byte[] backup = ConfigCodec.encode(schema, values, true);
            var restored = ConfigCodec.decode(schema, backup, true);
            check(restored.equals(schema.validate(values)));
            check(FeatureCatalog.enabled(schema, restored).equals(enabled));
        }
        // A pre-feature backup receives all nine defaults without changing existing settings.
        var oldDefinitions = FeatureDefinitions.all().stream()
                .filter(value -> !value.id().equals(CustomBalanceSettings.ID)).toList();
        var oldSchema = FeatureDefinitions.schema(oldDefinitions);
        var migrated = ConfigCodec.decode(schema, ConfigCodec.encode(oldSchema, Map.of(), true), true);
        for (var key : CustomBalanceSettings.ALL_SETTINGS) check(migrated.get(key.id()).equals(key.defaultValue()));
        for (var invalid : Map.of(CustomBalanceSettings.BALANCE_MODE.id(), "bogus",
                CustomBalanceSettings.LQT_AMOUNT.id(), "1".repeat(129)).entrySet()) {
            boolean rejected = false;
            try { schema.validate(Map.of(invalid.getKey(), invalid.getValue())); }
            catch (IllegalArgumentException expected) { rejected = true; }
            check(rejected);
        }
        byte[] damaged = ConfigCodec.encode(schema, values, true);
        damaged[0] ^= 1;
        boolean rejected = false;
        try { ConfigCodec.decode(schema, damaged, true); }
        catch (IllegalArgumentException | java.io.IOException expected) { rejected = true; }
        check(rejected);
        System.out.println("PASS custom balance: source amount rules, all eight switch combinations, one catalog entry, nine-key backup round-trip, old backup defaults, invalid and corrupt input rejection");
    }
}
