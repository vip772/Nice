package com.nice.mm.core;

import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureBudget;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.FeatureCategory;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureResourcePlan;
import com.nice.mm.core.feature.NewGroupMuteSettings;
import java.util.TreeMap;

/** Production setting, backup and catalog checks; native behavior is tested separately. */
public final class NewGroupMuteChecks {
    private static int checks;
    private static void check(boolean value, String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var feature = FeatureDefinitions.all().stream().filter(d -> d.id().equals(NewGroupMuteSettings.ID))
                .findFirst().orElseThrow();
        check(!NewGroupMuteSettings.ENABLED.defaultValue(), "Default off");
        check(feature.category() == FeatureCategory.GROUP, "Group category");
        check(feature.route().equals(NewGroupMuteSettings.ROUTE), "Search and enabled route");
        check(feature.supportsProcess("com.tencent.mm") && !feature.supportsProcess("com.tencent.mm:tools"), "Main process only");
        check(feature.versions().equals(java.util.Set.of(3180L)), "Verified host version only");
        check(feature.budget().equals(new FeatureBudget(2, 3, 1, 0, 0, 1, NewGroupMuteSettings.STATE_BYTES, 0, 0, 0)), "Actual owned peak");
        for (boolean backup : new boolean[]{false, true}) {
            for (boolean enabled : new boolean[]{false, true}) {
                var values = new TreeMap<>(schema.defaults());
                values.put(NewGroupMuteSettings.ENABLED.id(), enabled);
                var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup);
                check(restored.get(NewGroupMuteSettings.ENABLED.id()).equals(enabled), "Storage and backup preserve boolean");
                check(FeatureCatalog.enabled(schema, restored).stream().anyMatch(e -> e.id().equals(feature.id())) == enabled,
                        "Catalog follows single independent switch");
            }
        }
        var previous = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d -> !d.id().equals(feature.id())).toList());
        var upgraded = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previous, previous.defaults(), false), false);
        check(Boolean.FALSE.equals(upgraded.get(NewGroupMuteSettings.ENABLED.id())), "Old config adds default off");
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        var withoutNewGroup = new FeatureResourcePlan(FeatureDefinitions.all().stream()
                .filter(value -> !value.id().equals(NewGroupMuteSettings.ID)).toList());
        check(plan.total(FeatureBudget::cacheBytes) - withoutNewGroup.total(FeatureBudget::cacheBytes)
                == NewGroupMuteSettings.STATE_BYTES, "Includes bounded native working set");
        check(FeatureResourcePlan.MAX_CACHE_BYTES - plan.total(FeatureBudget::cacheBytes) == 8L * 1024,
                "Reviewed working set added; existing headroom retained");
        System.out.println("PASS new group mute settings " + checks + " assertions");
    }
}