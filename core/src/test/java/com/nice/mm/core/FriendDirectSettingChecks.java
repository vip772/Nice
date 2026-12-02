package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureBudget;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureResourcePlan;
import com.nice.mm.core.feature.FloatingChatFooterSettings;
import com.nice.mm.core.feature.FloatingChatHeaderSettings;
import com.nice.mm.core.feature.FloatingGroupStatisticsSettings;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Portable friend-direct activation remains independent of the statistics display. */
public final class FriendDirectSettingChecks {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var key = FloatingGroupStatisticsSettings.FRIEND_DIRECT_ENABLED;
        var definition = FeatureDefinitions.all().stream()
                .filter(item -> item.id().equals(FloatingGroupStatisticsSettings.FRIEND_DIRECT_ID))
                .findFirst().orElseThrow();
        var statistics = FeatureDefinitions.all().stream()
                .filter(item -> item.id().equals(FloatingGroupStatisticsSettings.ID))
                .findFirst().orElseThrow();
        check(key.featureId().equals("friend_direct") && key.type() == Boolean.class
                && !key.defaultValue() && key.backupPolicy() == BackupPolicy.INCLUDE,
                "Friend direct is an owned, default-off portable Boolean switch");
        check(schema.keys().stream().filter(item -> item.id().equals(key.id())).count() == 1,
                "The standard schema registers the activation key once");
        check(FloatingGroupStatisticsSettings.FRIEND_DIRECT_SETTINGS.equals(List.of(key))
                && definition.settings().equals(List.of(key))
                && definition.activationSwitches().equals(List.of(key)),
                "The independent feature owns only its own activation switch");
        check(definition.title().equals("好友直达")
                && definition.route().equals(FloatingGroupStatisticsSettings.ROUTE + "/friend-direct")
                && !definition.route().equals(statistics.route()),
                "The directory uses the named feature and a unique route into the statistics page");
        check(FloatingGroupStatisticsSettings.ALL_SETTINGS.equals(List.of(FloatingGroupStatisticsSettings.ENABLED))
                && statistics.activationSwitches().equals(List.of(FloatingGroupStatisticsSettings.ENABLED)),
                "The original statistics activation remains unchanged");
        check(FeatureCatalog.search("好友直达").equals(List.of(definition.catalogEntry())),
                "Search resolves to the real friend-direct entry");

        var previous = FeatureDefinitions.schema(FeatureDefinitions.all().stream()
                .filter(item -> !item.id().equals(definition.id())).toList());
        for (boolean backup : new boolean[]{false, true}) {
            for (int state = 0; state < 4; state++) {
                boolean friendEnabled = (state & 1) != 0;
                boolean statisticsEnabled = (state & 2) != 0;
                var values = new HashMap<String, Object>(schema.defaults());
                values.put(key.id(), friendEnabled);
                values.put(FloatingGroupStatisticsSettings.ENABLED.id(), statisticsEnabled);
                values.put(FloatingChatHeaderSettings.ENABLED.id(), true);
                values.put(FloatingChatFooterSettings.ENABLED.id(), true);
                var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup);
                check(restored.equals(values), "All settings survive local persistence and INCLUDE backup round trips");
                check(definition.enabledIn(restored) == friendEnabled
                        && definition.requiresInstallation(restored) == friendEnabled,
                        "Friend-direct activation does not depend on the statistics or floating switches");
                check(statistics.enabledIn(restored) == statisticsEnabled,
                        "Changing friend direct does not enable or disable statistics");
                check(FeatureCatalog.enabled(schema, restored).stream()
                                .anyMatch(item -> item.id().equals(definition.id())) == friendEnabled,
                        "The enabled directory follows the independent friend-direct switch");
            }
            var oldValues = new HashMap<String, Object>(previous.defaults());
            oldValues.put(FloatingGroupStatisticsSettings.ENABLED.id(), true);
            oldValues.put(FloatingChatHeaderSettings.ENABLED.id(), true);
            var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previous, oldValues, backup), backup);
            var expected = new HashMap<String, Object>(oldValues);
            expected.put(key.id(), false);
            check(migrated.equals(expected),
                    "Old configurations preserve statistics and gain friend direct disabled");
        }
        for (Object invalid : List.of("true", 1)) {
            boolean rejected = false;
            try { schema.validate(Map.of(key.id(), invalid)); }
            catch (IllegalArgumentException expected) { rejected = true; }
            check(rejected, "Invalid friend-direct types are refused by the real schema");
        }
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        var budget = plan.budget(definition.id());
        check(FloatingGroupStatisticsSettings.FRIEND_DIRECT_WORK_BYTES == 16L * 1024 * 1024
                && FloatingGroupStatisticsSettings.FRIEND_DIRECT_UI_BYTES == 1024L * 1024
                && budget.cacheBytes() == FloatingGroupStatisticsSettings.FRIEND_DIRECT_WORK_BYTES
                        + FloatingGroupStatisticsSettings.FRIEND_DIRECT_UI_BYTES,
                "The serial SQL/avatar worker and bounded UI have distinct accounted claims");
        check(budget.cacheEntries() == 2 && budget.taskSlots() == 1 && budget.capabilityLeases() == 1
                && budget.handles() == 5 && budget.ownedHandles() == 5 && definition.resourceLimit() == 7
                && budget.modifyingTargets() == 0 && budget.afterTargets() == 0,
                "Directory, runtime, reply/video senders and video main queue share one serial worker and seven scope slots");
        var previousPlan = new FeatureResourcePlan(FeatureDefinitions.all().stream()
                .filter(item -> !item.id().equals(definition.id())).toList());
        check(plan.total(FeatureBudget::cacheBytes) - previousPlan.total(FeatureBudget::cacheBytes)
                        == budget.cacheBytes(),
                "Friend direct alone contributes the new cache declaration");
        var cacheBytes = new ResourceBudget(plan.partitions(FeatureBudget::cacheBytes));
        var statisticsLease = cacheBytes.reserve(statistics.id(), plan.budget(statistics.id()).cacheBytes());
        try {
            var friendLease = cacheBytes.reserve(definition.id(), budget.cacheBytes());
            try {
                check(cacheBytes.used(definition.id()) == budget.cacheBytes(),
                        "The generated friend-direct partition accepts its exact declared limit");
                boolean rejected = false;
                try { cacheBytes.reserve(definition.id(), 1); }
                catch (java.util.concurrent.RejectedExecutionException expected) { rejected = true; }
                check(rejected && cacheBytes.used(definition.id()) == budget.cacheBytes(),
                        "One extra byte is refused without replacing existing claims");
            } finally { friendLease.close(); }
            check(cacheBytes.used(definition.id()) == 0
                    && cacheBytes.used(statistics.id()) == plan.budget(statistics.id()).cacheBytes(),
                    "Closing friend direct preserves the statistics owner's entire independent partition");
        } finally { statisticsLease.close(); }
        check(cacheBytes.used() == 0, "Both owners release all admitted cache bytes");
        System.out.println("friend_direct_cache_bytes=" + budget.cacheBytes()
                + " declared_cache_bytes=" + plan.total(FeatureBudget::cacheBytes)
                + " ceiling_bytes=" + FeatureResourcePlan.MAX_CACHE_BYTES
                + " remaining_bytes=" + (FeatureResourcePlan.MAX_CACHE_BYTES - plan.total(FeatureBudget::cacheBytes)));
        System.out.println("PASS friend direct: default-off INCLUDE key, independent activation/catalog, persistence/backup/old migration and exact resource partition with one-byte overflow refusal");
    }
}
