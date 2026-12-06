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
        retiredWishSettings();
        replyCapacityChecks();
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

    /** Shared reply quotas remain independent, including a rejected byte reservation. */
    private static void replyCapacityChecks() throws Exception {
        for (boolean transferFirst : new boolean[] {false, true}) {
            var redpacket = new java.util.ArrayList<AutoCloseable>();
            var transfer = new java.util.ArrayList<AutoCloseable>();
            try {
                for (int i = 0; i < 32; i++) {
                    redpacket.add(com.nice.mm.core.feature.PaymentReplyCapacity.reserve("auto_redpacket", 65536));
                    transfer.add(com.nice.mm.core.feature.PaymentReplyCapacity.reserve("auto_transfer", 65536));
                }
                rejectReply("auto_redpacket", 1);
                rejectReply("auto_transfer", 1);
                var first = transferFirst ? transfer : redpacket;
                String firstOwner = transferFirst ? "auto_transfer" : "auto_redpacket";
                for (AutoCloseable permit : first) permit.close();
                first.clear();
                rejectReply(transferFirst ? "auto_redpacket" : "auto_transfer", 1);
                for (int i = 0; i < 32; i++) first.add(com.nice.mm.core.feature.PaymentReplyCapacity.reserve(firstOwner, 65536));
            } finally {
                for (AutoCloseable permit : redpacket) permit.close();
                for (AutoCloseable permit : transfer) permit.close();
            }
        }
        rejectReply("auto_transfer", 2L * 1024 * 1024 + 1);
        var permits = new java.util.ArrayList<AutoCloseable>();
        try {
            for (int i = 0; i < 32; i++) permits.add(com.nice.mm.core.feature.PaymentReplyCapacity.reserve("auto_transfer", 1));
        } finally { for (AutoCloseable permit : permits) permit.close(); }
        System.out.println("PASS: production reply capacity two-owner 64-chain/4MiB bounds, independent 32-chain/2MiB quotas, both release orders and byte-rejection count rollback");
    }
    private static void rejectReply(String owner, long bytes) throws Exception {
        try {
            com.nice.mm.core.feature.PaymentReplyCapacity.reserve(owner, bytes).close();
            throw new AssertionError("Reply capacity accepted");
        } catch (java.util.concurrent.RejectedExecutionException expected) { /* Keep live owners charged. */ }
    }
    /** Decode the real pre-removal schema without dropping independent replies, notices or other features. */
    private static void retiredWishSettings() throws Exception {
        var schema = com.nice.mm.core.config.ConfigSchema.standard();
        var keys = new java.util.ArrayList<>(schema.keys());
        for (String name : java.util.List.of("hb_wish_enable", "hb_wish_random")) {
            keys.add(new com.nice.mm.core.config.SettingKey<>("auto_redpacket." + name, "auto_redpacket",
                    Boolean.class, false, 1, com.nice.mm.core.config.BackupPolicy.INCLUDE, value -> true));
        }
        for (String name : java.util.List.of("hb_wish_text", "hb_wish_templates")) {
            keys.add(new com.nice.mm.core.config.SettingKey<>("auto_redpacket." + name, "auto_redpacket",
                    String.class, "", 1, com.nice.mm.core.config.BackupPolicy.INCLUDE,
                    value -> value.length() <= 4096 && value.indexOf(0) < 0));
        }
        var previous = new com.nice.mm.core.config.ConfigSchema(keys);
        var values = new java.util.TreeMap<String, Object>(previous.defaults());
        values.putAll(AutoRedPacketSettings.patch(values, Map.of(
                "hb_auto_enable", true, "hb_reply_enable", true, "hb_reply_text", "保留自动回复",
                "hb_notify_toast_enable", true, "hb_notify_toast_text", "保留领取提示", "hb_stats_count", 7)));
        values.put(com.nice.mm.core.config.ConfigSchema.LOGGING_ENABLED.id(), true);
        values.put("auto_redpacket.hb_wish_enable", true);
        values.put("auto_redpacket.hb_wish_random", true);
        values.put("auto_redpacket.hb_wish_text", "旧祝福语");
        values.put("auto_redpacket.hb_wish_templates", "旧候选一|旧候选二");
        String retainedPresence = values.get(AutoRedPacketSettings.PRESENT.id()).toString();
        values.put(AutoRedPacketSettings.PRESENT.id(), retainedPresence
                + ",hb_wish_enable,hb_wish_random,hb_wish_text,hb_wish_templates");

        for (boolean backup : new boolean[] { false, true }) {
            byte[] bytes = com.nice.mm.core.config.ConfigCodec.encode(previous, values, backup);
            check(Boolean.TRUE.equals(com.nice.mm.core.config.ConfigCodec.decode(previous, bytes, backup)
                    .get("auto_redpacket.hb_wish_enable")));
            Map<String, Object> restored = com.nice.mm.core.config.ConfigCodec.decode(schema, bytes, backup);
            check(restored.equals(com.nice.mm.core.config.ConfigCodec.decodeCurrentOrLegacy(bytes, backup)));
            check(restored.get(AutoRedPacketSettings.PRESENT.id()).equals(retainedPresence));
            check(restored.keySet().stream().noneMatch(id -> id.startsWith("auto_redpacket.hb_wish_")));
            var snapshot = AutoRedPacketSettings.snapshot(restored);
            check(snapshot.getBoolean("hb_auto_enable", false));
            check(snapshot.getBoolean("hb_reply_enable", false));
            check(snapshot.getString("hb_reply_text", "").equals("保留自动回复"));
            check(snapshot.getBoolean("hb_notify_toast_enable", false));
            check(snapshot.getString("hb_notify_toast_text", "").equals("保留领取提示"));
            check(Boolean.TRUE.equals(restored.get(com.nice.mm.core.config.ConfigSchema.LOGGING_ENABLED.id())));
            check(backup ? !snapshot.contains("hb_stats_count") : snapshot.getInt("hb_stats_count", 0) == 7);
            byte[] exported = com.nice.mm.core.config.ConfigCodec.encode(schema, restored, backup);
            check(com.nice.mm.core.config.ConfigCodec.decode(schema, exported, backup).equals(restored));
            String exportedText = new String(exported, java.nio.charset.StandardCharsets.ISO_8859_1);
            check(!exportedText.contains("hb_wish_"));
        }
        for (String name : java.util.List.of("hb_wish_enable", "hb_wish_random", "hb_wish_text", "hb_wish_templates")) {
            check(!AutoRedPacketSettings.BY_SOURCE_KEY.containsKey(name));
            try {
                AutoRedPacketSettings.patch(schema.defaults(), Map.of(name, true));
                throw new AssertionError("Retired wish setting accepted for writing");
            } catch (IllegalArgumentException expected) { /* Read compatibility never re-enables retired writes. */ }
        }
        for (String presence : java.util.List.of("hb_wish_enable", "hb_wish_enable,hb_wish_text")) {
            var onlyRetired = new java.util.TreeMap<String, Object>(previous.defaults());
            onlyRetired.put(AutoRedPacketSettings.PRESENT.id(), presence);
            var restored = com.nice.mm.core.config.ConfigCodec.decode(schema,
                    com.nice.mm.core.config.ConfigCodec.encode(previous, onlyRetired, false), false);
            check(restored.get(AutoRedPacketSettings.PRESENT.id()).equals(""));
            AutoRedPacketSettings.snapshot(restored);
        }
        // Retired values and presence remain strict; format-3 future fields stay opaque, never retired.
        for (Map.Entry<String, Object> invalid : java.util.List.of(
                Map.entry("auto_redpacket.hb_wish_unknown", (Object) true),
                Map.entry("auto_redpacket.hb_wish_enable", (Object) "wrong type"),
                Map.entry("auto_redpacket.hb_wish_text", (Object) "x".repeat(4097)),
                Map.entry(AutoRedPacketSettings.PRESENT.id(), (Object) "hb_wish_enable,hb_unknown"),
                Map.entry(AutoRedPacketSettings.PRESENT.id(), (Object) "hb_wish_enable,"),
                Map.entry(AutoRedPacketSettings.PRESENT.id(), (Object) "hb_wish_enable,hb_stats_count"))) {
            var permissiveKeys = new java.util.ArrayList<>(previous.keys());
            permissiveKeys.removeIf(key -> key.id().equals(invalid.getKey()));
            var valueType = invalid.getValue() instanceof Boolean ? Boolean.class : String.class;
            if (valueType == Boolean.class) {
                permissiveKeys.add(new com.nice.mm.core.config.SettingKey<>(invalid.getKey(), "fixture",
                        Boolean.class, false, 1, com.nice.mm.core.config.BackupPolicy.INCLUDE, value -> true));
            } else {
                permissiveKeys.add(new com.nice.mm.core.config.SettingKey<>(invalid.getKey(), "fixture",
                        String.class, "", 1, com.nice.mm.core.config.BackupPolicy.INCLUDE, value -> true));
            }
            var fixture = new com.nice.mm.core.config.ConfigSchema(permissiveKeys);
            byte[] bytes = com.nice.mm.core.config.ConfigCodec.encode(fixture,
                    Map.of(invalid.getKey(), invalid.getValue()), true);
            if (invalid.getKey().equals("auto_redpacket.hb_wish_unknown")) {
                var forward = com.nice.mm.core.config.ConfigCodec.decode(schema, bytes, true);
                check(forward.containsKey(invalid.getKey()) && !(forward.get(invalid.getKey()) instanceof Boolean));
                check(!schema.knownValues(forward).containsKey(invalid.getKey()));
                check(Boolean.TRUE.equals(com.nice.mm.core.config.ConfigCodec.decode(fixture,
                        com.nice.mm.core.config.ConfigCodec.encode(schema, forward, true), true).get(invalid.getKey())));
                continue;
            }
            try {
                com.nice.mm.core.config.ConfigCodec.decode(schema, bytes, true);
                throw new AssertionError("Invalid retired configuration accepted: " + invalid.getKey());
            } catch (java.io.IOException expected) { /* Removals do not weaken config validation. */ }
        }
        System.out.println("PASS: retired wish local/backup decode preserves other settings, rejects retired writes and invalid data");
    }

}
