package com.nice.mm.core;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.*;
public final class FakeScanCameraSettingChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var key = FakeScanCameraSettings.ENABLED;
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(key.featureId())).findFirst().orElseThrow();
        check(!key.defaultValue() && key.backupPolicy() == BackupPolicy.INCLUDE);
        check(definition.category() == FeatureCategory.ADVANCED && definition.settings().equals(List.of(key)));
        check(definition.route().equals(FakeScanCameraSettings.ROUTE) && definition.versions().equals(Set.of(3180L)));
        check(definition.budget().equals(new FeatureBudget(16, 17, 1, 0, 0, 0, 0, 1, 0, 0)));
        check(FeatureCatalog.search(FakeScanCameraSettings.TITLE).stream().anyMatch(e -> e.id().equals(key.featureId())));
        var enabled = new HashMap<String,Object>(schema.defaults()); enabled.put(key.id(), true);
        var oldSchema = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d -> !d.id().equals(key.featureId())).toList());
        for (boolean backup : new boolean[]{false, true}) {
            var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, enabled, backup), backup);
            check(Boolean.TRUE.equals(restored.get(key.id())) && definition.enabledIn(restored));
            check(FeatureCatalog.enabled(schema, restored).stream().filter(e -> e.id().equals(key.featureId())).count() == 1);
            var old = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(oldSchema, oldSchema.defaults(), backup), backup);
            check(Boolean.FALSE.equals(old.get(key.id())));
        }
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        check(plan.total(FeatureBudget::cacheBytes) <= FeatureResourcePlan.MAX_CACHE_BYTES);
        System.out.println("PASS fake scan default-off/category/search/one activation/persistence/backup/old-schema migration and exact resource declaration");
    }
}
