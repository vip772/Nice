package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.*;

/** The source exposes one switch; snapshots and native identities never enter portable configuration. */
public final class FloatingGroupStatisticsSettingChecks {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(FloatingGroupStatisticsSettings.ID)).findFirst().orElseThrow();
        var key = FloatingGroupStatisticsSettings.ENABLED;
        check(!key.defaultValue() && key.backupPolicy() == BackupPolicy.INCLUDE, "Independent default-off portable switch");
        check(definition.settings().equals(List.of(key)) && definition.activationSwitches().equals(List.of(key)), "Source single-switch contract");
        check(definition.title().equals("悬浮群聊统计") && definition.route().equals("floating-extension/group-statistics"), "Real title and route");
        for (String query : List.of("悬浮群聊统计", "群员性别好友统计"))
            check(FeatureCatalog.search(query).equals(List.of(definition.catalogEntry())), "Direct source/target search identity");
        check(FeatureCatalog.search("悬浮扩展").size() == 4, "Four real floating entries");
        var keys = List.of(key, FloatingChatHeaderSettings.ENABLED, FloatingChatFooterSettings.ENABLED, FloatingHomeBarSettings.ENABLED);
        var previous = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d -> !d.id().equals(definition.id())).toList());
        for (boolean backup : new boolean[]{false, true}) {
            for (int state = 0; state < 16; state++) {
                var values = new HashMap<String, Object>(schema.defaults());
                for (int i = 0; i < keys.size(); i++) values.put(keys.get(i).id(), (state & (1 << i)) != 0);
                var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup);
                check(restored.equals(values), "All independent floating switches survive persistence/backup");
                check(definition.enabledIn(restored) == ((state & 1) != 0), "Statistics never depend on other floating settings");
                check(FeatureCatalog.enabled(schema, restored).size() == 1 + Integer.bitCount(state), "Independent enabled directory");
            }
            var old = new HashMap<String, Object>(previous.defaults());
            old.put(FloatingChatHeaderSettings.ENABLED.id(), true);
            var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previous, old, backup), backup);
            check(restored.get(key.id()).equals(false) && restored.get(FloatingChatHeaderSettings.ENABLED.id()).equals(true), "Old configuration preserves native title settings and gains off switch");
        }
        check(!key.accepts(null) && !key.accepts("true") && !key.accepts(1), "Bad switch types refused");
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        check(plan.budget(definition.id()).cacheBytes() == FloatingGroupStatisticsSettings.STATE_BYTES, "16MiB serial read + 1MiB bounded UI reserved");
        check(plan.budget(definition.id()).taskSlots() == 2 && plan.budget(definition.id()).cacheEntries() == 2, "One serial query plus task exit tail, two weighted claims");
        check(FeatureResourcePlan.MAX_CACHE_BYTES == 528L * 1024 * 1024
                + GroupMemberHistorySettings.STATE_BYTES + FloatingGroupStatisticsSettings.FRIEND_DIRECT_STATE_BYTES
                + 6L * 1024 * 1024 + GroupLeaveMonitorSettings.STATE_BYTES + GroupRenameMonitorSettings.STATE_BYTES
                + ChatToolbarSettings.STATE_BYTES + VoiceToTextSettings.STATE_BYTES + VoicePreviewSettings.STATE_BYTES + GroupNicknameWidthSettings.STATE_BYTES
                + ChatVoiceSaveSettings.STATE_BYTES + MultiVoiceForwardSettings.STATE_BYTES + MultiVoiceMergeSettings.STATE_BYTES + NewGroupMuteSettings.STATE_BYTES + HomeCapsuleSettings.STATE_BYTES
                && plan.total(FeatureBudget::cacheBytes) <= FeatureResourcePlan.MAX_CACHE_BYTES,
                "Audited whole directory admission includes independent friend-direct and real-tail claims");
        check(plan.partitions(FeatureBudget::cacheBytes).get(definition.id()) == FloatingGroupStatisticsSettings.STATE_BYTES, "Generated owner partition matches definition");
        System.out.println("PASS floating group statistics: source single switch, 16 independent floating states, persistence/backup/old migration, catalog and declared resource partition");
    }
}
