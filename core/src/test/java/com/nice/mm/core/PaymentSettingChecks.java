package com.nice.mm.core;

import com.nice.mm.core.feature.PaymentSettingSnapshot;
import com.nice.mm.core.feature.AutoRedPacketSettings;
import com.nice.mm.core.feature.PaymentConfigMutation;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Source preferences distinguish absent group steps from an explicitly empty sequence. */
public final class PaymentSettingChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        check(com.nice.mm.core.feature.PaymentVibrationPattern.valid("0,180,80,180"));
        for (String invalid : new String[] {"", "0", "0,0", "0,-1", "0,5001", "0,5000,5000,1", "0,1,"}) {
            check(!com.nice.mm.core.feature.PaymentVibrationPattern.valid(invalid));
        }
        var dailySchema = new com.nice.mm.core.config.ConfigSchema(AutoRedPacketSettings.ALL_SETTINGS);
        Map<String, Object> daily = new HashMap<>(dailySchema.defaults());
        daily.putAll(AutoRedPacketSettings.patch(daily, Map.of("hb_stats_count", 7, "hb_stats_amount", 1000, "hb_stats_today", 99)));
        var changes = com.nice.mm.core.feature.PaymentDailyStatistics.record(AutoRedPacketSettings.snapshot(daily), true, 0, "2026-11-11");
        daily.putAll(AutoRedPacketSettings.patch(daily, changes));
        check(AutoRedPacketSettings.snapshot(daily).getInt("hb_stats_today", 0) == 1);
        check(AutoRedPacketSettings.snapshot(daily).getInt("hb_stats_count", 0) == 8);
        daily.putAll(AutoRedPacketSettings.patch(daily, com.nice.mm.core.feature.PaymentDailyStatistics.record(AutoRedPacketSettings.snapshot(daily), null, 125, "2026-11-11")));
        check(AutoRedPacketSettings.snapshot(daily).getInt("hb_stats_today_amount", 0) == 125);
        daily.putAll(AutoRedPacketSettings.patch(daily, com.nice.mm.core.feature.PaymentDailyStatistics.record(AutoRedPacketSettings.snapshot(daily), true, 0, "2026-11-12")));
        check(AutoRedPacketSettings.snapshot(daily).getInt("hb_stats_today", 0) == 1);
        check(AutoRedPacketSettings.snapshot(daily).getInt("hb_stats_today_amount", -1) == 0);
        check(AutoRedPacketSettings.snapshot(daily).getInt("hb_stats_amount", 0) == 1125);
        var dailyBackup = AutoRedPacketSettings.snapshot(com.nice.mm.core.config.ConfigCodec.decode(dailySchema,
                com.nice.mm.core.config.ConfigCodec.encode(dailySchema, daily, true), true));
        check(!dailyBackup.contains("hb_stats_day") && !dailyBackup.contains("hb_stats_today_amount"));
        Map<String, Object> values = new HashMap<>();
        values.put("hb_reply_group_items_v1", "");
        values.put("hb_auto_enable", false);
        values.put("hb_auto_delay_value", 25);
        Set<String> present = new HashSet<>(Set.of("hb_auto_delay_value"));
        PaymentSettingSnapshot absent = new PaymentSettingSnapshot(values, present);
        check(!absent.contains("hb_reply_group_items_v1"));
        check(absent.getString("hb_reply_group_items_v1", "ordinary steps").equals("ordinary steps"));
        check(absent.getString("hb_notify_toast_text", "custom notification").equals("custom notification"));
        check(absent.getBoolean("hb_auto_enable", true));
        check(absent.getInt("hb_auto_delay_value", 0) == 25);
        check(absent.getString("hb_auto_delay_value", "wrong type").equals("wrong type"));
        present.add("hb_reply_group_items_v1");
        present.add("hb_auto_enable");
        values.put("hb_auto_delay_value", 90);
        check(absent.getInt("hb_auto_delay_value", 0) == 25);
        check(!absent.contains("hb_reply_group_items_v1"));
        PaymentSettingSnapshot explicit = new PaymentSettingSnapshot(values, present);
        check(explicit.contains("hb_reply_group_items_v1"));
        check(explicit.getString("hb_reply_group_items_v1", "ordinary steps").isEmpty());
        check(!explicit.getBoolean("hb_auto_enable", true));
        try {
            new PaymentSettingSnapshot(Map.of("hb_auto_enable", false), Set.of("hb_missing"));
            throw new AssertionError();
        } catch (IllegalArgumentException expected) { /* Missing value cannot masquerade as present. */ }
        try {
            new PaymentSettingSnapshot(Map.of("hb_auto_enable", 1L), Set.of());
            throw new AssertionError();
        } catch (IllegalArgumentException expected) { /* Unified schema has no Long values. */ }
        var definitions = com.nice.mm.core.feature.AutoRedPacketSettings.ALL_SETTINGS;
        var schema = new com.nice.mm.core.config.ConfigSchema(definitions);
        Map<String, Object> config = new HashMap<>(schema.defaults());
        check(!com.nice.mm.core.feature.AutoRedPacketSettings.snapshot(config).getBoolean("hb_auto_enable", true));
        check(com.nice.mm.core.feature.AutoRedPacketSettings.snapshot(config)
                .getString("hb_notify_toast_text", "custom notification").equals("custom notification"));
        config.putAll(com.nice.mm.core.feature.AutoRedPacketSettings.patch(config,
                Map.of("hb_reply_group_items_v1", "", "hb_auto_enable", true, "hb_notify_vibrate_mode", 1, "hb_notify_vibrate_pattern", "0,120,60,120")));
        schema.validate(config);
        var restored = com.nice.mm.core.feature.AutoRedPacketSettings.snapshot(config);
        check(restored.getBoolean("hb_auto_enable", false));
        check(restored.contains("hb_reply_group_items_v1"));
        check(restored.getString("hb_reply_group_items_v1", "fallback").isEmpty());
        byte[] encoded = com.nice.mm.core.config.ConfigCodec.encode(schema, config, true);
        var roundTrip = com.nice.mm.core.config.ConfigCodec.decode(schema, encoded, true);
        var backup = com.nice.mm.core.feature.AutoRedPacketSettings.snapshot(roundTrip);
        check(backup.contains("hb_reply_group_items_v1"));
        check(backup.getBoolean("hb_auto_enable", false));
        check(backup.getInt("hb_notify_vibrate_mode", 0) == 1);
        check(backup.getString("hb_notify_vibrate_pattern", "").equals("0,120,60,120"));
        config.putAll(AutoRedPacketSettings.patch(config, Map.of(
                "hb_stats_count", 7, "hb_block_new_group_known", "sample@chatroom")));
        var localBytes = com.nice.mm.core.config.ConfigCodec.encode(schema, config, false);
        var local = AutoRedPacketSettings.snapshot(
                com.nice.mm.core.config.ConfigCodec.decode(schema, localBytes, false));
        check(local.contains("hb_stats_count") && local.getInt("hb_stats_count", -1) == 7);
        check(local.contains("hb_block_new_group_known"));
        var backupValues = com.nice.mm.core.config.ConfigCodec.decode(schema,
                com.nice.mm.core.config.ConfigCodec.encode(schema, config, true), true);
        var isolatedBackup = AutoRedPacketSettings.snapshot(backupValues);
        check(!isolatedBackup.contains("hb_stats_count"));
        check(!isolatedBackup.contains("hb_block_new_group_known"));
        check(isolatedBackup.getInt("hb_stats_count", -1) == -1);
        check(isolatedBackup.contains("hb_reply_group_items_v1"));
        for (Map<String, Object> invalid : java.util.List.of(
                Map.<String, Object>of(AutoRedPacketSettings.PRESENT.id(), "hb_stats_count"),
                Map.<String, Object>of(AutoRedPacketSettings.RUNTIME_PRESENT.id(), "hb_auto_enable"),
                Map.<String, Object>of(AutoRedPacketSettings.PRESENT.id(), "hb_auto_enable,"),
                Map.<String, Object>of(AutoRedPacketSettings.RUNTIME_PRESENT.id(), 1),
                Map.<String, Object>of(AutoRedPacketSettings.PRESENT.id(), "hb_unknown"))) {
            try {
                AutoRedPacketSettings.snapshot(invalid);
                throw new AssertionError("Malformed presence accepted");
            } catch (IllegalArgumentException expected) { /* Must reject malformed metadata. */ }
        }
        Map<String, Object> expectAbsent = new HashMap<>();
        expectAbsent.put("hb_reply_group_items_v1", null);
        Map<String, Object> transactionBase = new HashMap<>(schema.defaults());
        var committed = PaymentConfigMutation.apply(transactionBase, expectAbsent,
                Map.of("hb_reply_group_items_v1", ""));
        check(AutoRedPacketSettings.snapshot(committed).contains("hb_reply_group_items_v1"));
        check(!AutoRedPacketSettings.snapshot(transactionBase).contains("hb_reply_group_items_v1"));
        try {
            PaymentConfigMutation.apply(committed, expectAbsent, Map.of("hb_reply_group_items_v1", "stale"));
            throw new AssertionError("Stale transaction accepted");
        } catch (PaymentConfigMutation.ConflictException expected) { /* Empty differs from absent. */ }
        var unrelated = new HashMap<>(committed);
        unrelated.putAll(AutoRedPacketSettings.patch(unrelated, Map.of("hb_auto_enable", true)));
        var merged = PaymentConfigMutation.apply(unrelated, Map.of("hb_reply_group_items_v1", ""),
                Map.of("hb_reply_group_items_v1", "updated"));
        check(AutoRedPacketSettings.snapshot(merged).getBoolean("hb_auto_enable", false));
        check(AutoRedPacketSettings.snapshot(merged).getString("hb_reply_group_items_v1", "").equals("updated"));
        try {
            PaymentConfigMutation.apply(committed, Map.of(), Map.of("hb_auto_enable", false));
            throw new AssertionError("Unchecked transaction accepted");
        } catch (IllegalArgumentException expected) { /* Every changed field needs an expectation. */ }
        Map<String, Object> dependencies = new HashMap<>();
        dependencies.put("hb_stats_count", null);
        dependencies.put("hb_auto_enable", false);
        var dependencyBase = new HashMap<>(schema.defaults());
        dependencyBase.putAll(AutoRedPacketSettings.patch(dependencyBase, Map.of("hb_auto_enable", true)));
        PaymentConfigMutation.validateHost(dependencies, Map.of("hb_stats_count", 1));
        try {
            PaymentConfigMutation.apply(dependencyBase, dependencies, Map.of("hb_stats_count", 1));
            throw new AssertionError("Changed read dependency accepted");
        } catch (PaymentConfigMutation.ConflictException expected) { /* Recompute against new enable/template. */ }
        PaymentConfigMutation.validateHost(Map.of("hb_stats_count", 0), Map.of("hb_stats_count", 1));
        for (Map<String, Object> denied : java.util.List.of(
                Map.<String, Object>of("hb_auto_enable", true),
                Map.<String, Object>of("hb_rule_templates_v1", "replacement"),
                Map.<String, Object>of("hb_stats_count", "wrong type"),
                Map.<String, Object>of("hb_unknown", 1))) {
            try {
                PaymentConfigMutation.validateHost(denied, denied);
                throw new AssertionError("Host-writable restriction bypassed");
            } catch (IllegalArgumentException expected) { /* Host cannot modify arbitrary settings. */ }
        }
        System.out.println("PASS: payment absence/empty semantics, backup presence isolation and conflict-safe merge");
    }
}
