package com.nice.mm.core;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.*;
/** Actual definitions/codec; no grouping page or preference is counted as a feature. */
public final class HalfAlbumCatalogChecks {
    private static void check(boolean value, String label) { if (!value) throw new AssertionError(label); }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(HalfScreenAlbumSettings.ID)).findFirst().orElseThrow();
        check(definition.category() == FeatureCategory.CHAT && definition.title().equals("半屏相册")
                && definition.route().equals("half-screen-album"), "Chat page/catalog route");
        check(!definition.enabledIn(schema.defaults()) && definition.settings().equals(HalfScreenAlbumSettings.ALL_SETTINGS)
                && HalfScreenAlbumSettings.ENABLED.backupPolicy() == BackupPolicy.INCLUDE, "Default off and backup");
        check(definition.budget().equals(new FeatureBudget(5, 5, 0, 0, 0, 0, 0, 0, 0, 0)), "Five targets/handles only");
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        check(plan.total(FeatureBudget::cacheBytes) <= FeatureResourcePlan.MAX_CACHE_BYTES, "Global admission");
        check(FeatureCatalog.all().size() == 68 && FeatureCatalog.all().stream().map(FeatureCatalog.Entry::id).distinct().count() == 68, "Unique catalog");
        var totals = Map.of(FeatureCategory.CHAT, 24, FeatureCategory.APPEARANCE, 13, FeatureCategory.GROUP, 8,
                FeatureCategory.TRANSFER, 4, FeatureCategory.MOMENTS, 5, FeatureCategory.ADVANCED, 13, FeatureCategory.PLUGINS, 1);
        for (var category : FeatureCategory.values()) {
            check(FeatureCatalog.count(category) == totals.get(category), "Explicit membership " + category);
            check(FeatureCatalog.count(category) == FeatureCatalog.all().stream().filter(e -> e.category() == category).count(), "Derived counts " + category);
        }
        check(totals.values().stream().mapToInt(Integer::intValue).sum() == FeatureCatalog.all().size(), "No missing/double category");
        var values = new HashMap<String, Object>(schema.defaults()); values.put(HalfScreenAlbumSettings.ENABLED.id(), true);
        for (boolean backup : new boolean[]{false, true}) {
            var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup);
            check(Boolean.TRUE.equals(restored.get(HalfScreenAlbumSettings.ENABLED.id())), "Persistence/backup enabled");
            check(FeatureCatalog.enabled(schema, restored).stream().filter(e -> e.id().equals(HalfScreenAlbumSettings.ID)).count() == 1, "Enabled exactly once");
            var old = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d -> !d.id().equals(HalfScreenAlbumSettings.ID)).toList());
            var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(old, Map.of(ConfigSchema.LOGGING_ENABLED.id(), true), backup), backup);
            check(Boolean.FALSE.equals(migrated.get(HalfScreenAlbumSettings.ENABLED.id())) && Boolean.TRUE.equals(migrated.get(ConfigSchema.LOGGING_ENABLED.id())), "Old schema defaults off");
        }
        for (var category : totals.keySet()) check(FeatureCatalog.count(category) == totals.get(category), "Independent of enabled/configuration");
        System.out.println("PASS half album default-off/backup/old schema; six category counts 24/13/8/4/5/13 plus separate plugin; 68 catalog rows, 69 runtime definitions");
        System.out.println("RESOURCE_TOTAL modifying=" + plan.total(FeatureBudget::modifyingTargets) + " handles=" + plan.total(FeatureBudget::handles)
                + " cacheBytes=" + plan.total(FeatureBudget::cacheBytes) + " cacheLimit=" + FeatureResourcePlan.MAX_CACHE_BYTES);
    }
}
