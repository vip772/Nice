package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureBudget;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.FeatureCategory;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureResourcePlan;
import com.nice.mm.core.feature.GroupNicknameWidthSettings;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Configuration, category, backup and declared-capacity checks for the migrated group feature. */
public final class GroupNicknameWidthChecks {
    private GroupNicknameWidthChecks() { }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        var settings = GroupNicknameWidthSettings.ENABLED;
        var schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream()
                .filter(item -> item.id().equals(GroupNicknameWidthSettings.ID)).findFirst().orElseThrow();
        check(definition.category() == FeatureCategory.GROUP
                        && definition.title().equals("解除群成员昵称长度上限")
                        && definition.route().equals("group-nickname-width"),
                "Feature is registered under the group category and route");
        check(definition.settings().equals(List.of(settings)) && !settings.defaultValue()
                        && settings.backupPolicy() == BackupPolicy.INCLUDE
                        && schema.keys().contains(settings),
                "One default-off setting belongs to the unified schema and backup");
        check(definition.processes().equals(java.util.Set.of("com.tencent.mm"))
                        && definition.versions().equals(java.util.Set.of(3180L)),
                "Only the verified WeChat process and 3180 host version are admitted");
        check(GroupNicknameWidthSettings.STATE_BYTES == 64L * 1024
                        && definition.resourceLimit() == 3
                        && definition.budget().equals(new FeatureBudget(1, 2, 1, 0, 0, 1,
                                GroupNicknameWidthSettings.STATE_BYTES, 0, 0, 0)),
                "One shared subscription, one owned state, and one bounded ledger are declared");
        check(FeatureCatalog.count(FeatureCategory.GROUP) == 7
                        && FeatureCatalog.search("解除群成员昵称长度上限").stream()
                                .anyMatch(item -> item.id().equals(definition.id())
                                        && item.route().equals(definition.route())),
                "Category count and search use the registered route");

        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        check(plan.modifyingPartitions().get("chat_name_sharing") == 2,
                "The existing two physical chat-name targets keep their partition");
        check(plan.total(FeatureBudget::cacheBytes) <= FeatureResourcePlan.MAX_CACHE_BYTES
                        && FeatureResourcePlan.MAX_CACHE_BYTES - plan.total(FeatureBudget::cacheBytes) == 32L * 1024,
                "The 64 KiB ledger is included in the ceiling with the existing 32 KiB headroom preserved");

        var oldSchema = FeatureDefinitions.schema(FeatureDefinitions.all().stream()
                .filter(item -> !item.id().equals(definition.id())).toList());
        for (boolean backup : new boolean[]{false, true}) {
            var old = ConfigCodec.encode(oldSchema, Map.of(), backup);
            check(Boolean.FALSE.equals(ConfigCodec.decodeCurrentOrLegacy(old, backup).get(settings.id())),
                    "Older Nice configuration defaults the new feature off");
            for (boolean enabled : new boolean[]{false, true}) {
                var values = new HashMap<String, Object>(schema.defaults());
                values.put(settings.id(), enabled);
                var encoded = ConfigCodec.encode(schema, values, backup);
                var restored = ConfigCodec.decodeCurrentOrLegacy(encoded, backup);
                check(Boolean.valueOf(enabled).equals(restored.get(settings.id())),
                        "Configuration and backup preserve the feature switch");
                check(FeatureCatalog.enabled(schema, restored).stream()
                                .anyMatch(item -> item.id().equals(definition.id())) == enabled,
                        "Restored switch controls the enabled catalog");
            }
        }
        System.out.println("PASS group nickname width definition, default-off backup, search, route and resource admission");
    }
}
