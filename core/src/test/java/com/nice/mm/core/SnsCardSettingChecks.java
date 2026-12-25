package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import java.util.HashMap;

public final class SnsCardSettingChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        ConfigSchema schema = ConfigSchema.standard();
        var feature = FeatureDefinitions.all().stream().filter(d -> d.id().equals(SnsCardSettings.ID)).findFirst().orElseThrow();
        check(feature.category() == FeatureCategory.MOMENTS);
        check(!feature.enabledIn(schema.defaults()));
        check(SnsCardSettings.ENABLED.backupPolicy() == BackupPolicy.INCLUDE);
        check(FeatureCatalog.search(SnsCardSettings.TITLE).size() == 1);
        check(FeatureCatalog.search(SnsCardSettings.TITLE).get(0).route().equals(SnsCardSettings.ROUTE));
        for (boolean on : new boolean[]{false, true}) for (boolean backup : new boolean[]{false, true}) {
            var values = new HashMap<String, Object>(schema.defaults());
            values.put(SnsCardSettings.ENABLED.id(), on);
            var restored = ConfigCodec.decode(schema, ConfigCodec.encode(schema, values, backup), backup);
            check(feature.enabledIn(restored) == on);
            for (var other : FeatureDefinitions.all()) if (!other.id().equals(SnsCardSettings.ID))
                check(other.enabledIn(restored) == other.enabled().defaultValue());
        }
        var previous = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d -> !d.id().equals(SnsCardSettings.ID)).toList());
        check(!feature.enabledIn(ConfigCodec.decode(schema, ConfigCodec.encode(previous, previous.defaults(), false), false)));
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        var budget = plan.budget(SnsCardSettings.ID);
        check(budget.modifyingTargets() == 3 && budget.afterTargets() == 2 && budget.handles() == 6);
        check(budget.ownedHandles() == 1 && budget.taskSlots() == 0 && budget.capabilityLeases() == 0);
        check(budget.cacheEntries() == 1 && budget.cacheBytes() == SnsCardSettings.STATE_BYTES);
        check(FeatureResourcePlan.MAX_CACHE_BYTES - plan.total(FeatureBudget::cacheBytes) == 8L * 1024);
        System.out.println("PASS Moments card default-off/catalog/backup/legacy/independence/resource declaration");
    }
}
