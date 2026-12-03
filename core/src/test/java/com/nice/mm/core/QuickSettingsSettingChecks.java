package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class QuickSettingsSettingChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(QuickSettingsSettings.ID)).findFirst().orElseThrow();
        check(definition.enabledIn(schema.defaults()));
        check(!Boolean.TRUE.equals(schema.defaults().get(QuickTerminateSettings.ENABLED.id())));
        check(FeatureCatalog.enabled(schema, Map.of()).stream().map(FeatureCatalog.Entry::id).toList().equals(List.of(QuickSettingsSettings.ID)));
        check(FeatureCatalog.search("快捷设置").size() == 1);
        check(FeatureDefinitions.all().stream().filter(d -> d.enabled().defaultValue()).toList().equals(List.of(definition)));
        for (boolean enabled : new boolean[]{false, true}) for (boolean backup : new boolean[]{false, true}) {
            for (boolean terminate : new boolean[]{false, true}) {
                var values = new HashMap<String,Object>(schema.defaults());
                values.put(QuickSettingsSettings.ENABLED.id(), enabled);
                values.put(QuickTerminateSettings.ENABLED.id(), terminate);
                var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup);
                check(definition.enabledIn(restored) == enabled);
                check(restored.get(QuickTerminateSettings.ENABLED.id()).equals(terminate));
            }
            var previous = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d -> !d.id().equals(definition.id())).toList());
            var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previous, Map.of(), backup), backup);
            check(definition.enabledIn(restored));
        }
        var unauthorized = new SettingKey<>("other.enabled", "other", Boolean.class, true, 1, BackupPolicy.INCLUDE, value -> true);
        boolean rejected = false;
        try { new FeatureDefinition("other", "Other", "", "other", unauthorized, List.of(unauthorized), Set.of("com.tencent.mm"), Set.of(3180L), 1); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected);
        rejected = false;
        try { new FeatureCatalog.Entry("other", "Other", "", "other", unauthorized); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected);
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        check(plan.budget(QuickTerminateSettings.ID).modifyingTargets() == 0);
        check(plan.budget(QuickSettingsSettings.ID).modifyingTargets() == 0);
        check(plan.modifyingPartitions().get("plus_menu_sharing") == 2);
        check(plan.budget(QuickSettingsSettings.ID).handles() == 4 && plan.budget(QuickSettingsSettings.ID).ownedHandles() == 1);
        check(plan.budget(QuickSettingsSettings.ID).taskSlots() == 0 && plan.budget(QuickSettingsSettings.ID).cacheBytes() == 0);
        System.out.println("PASS quick settings default-on exception, independent switches, explicit false persistence, backup/legacy restore, catalog and bounded shared plan");
    }
}
