package com.nice.mm.core;
import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureBudget;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureResourcePlan;
import com.nice.mm.core.feature.HomeTextColorSettings;
import java.util.HashMap;
import java.util.Map;

/** Source grammar, independent defaults, migration, backup and admission boundaries. */
public final class HomeTextColorSettingChecks {
    private HomeTextColorSettingChecks() { }
    private static void check(boolean value, String label) { if (!value) throw new AssertionError(label); }
    public static void main(String[] arguments) throws Exception {
        var schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream()
                .filter(item -> item.id().equals(HomeTextColorSettings.ID)).findFirst().orElseThrow();
        var values = new HashMap<String, Object>(schema.defaults());
        check(!definition.enabledIn(values), "default disabled");
        check(definition.route().equals("text-color/home"), "real route");
        check(HomeTextColorSettings.ALL_SETTINGS.size() == 3, "three source settings");
        for (var key : HomeTextColorSettings.ALL_SETTINGS)
            check(schema.keys().contains(key) && key.backupPolicy() == BackupPolicy.INCLUDE
                    && key.featureId().equals(HomeTextColorSettings.ID), "complete independent backup");
        check(HomeTextColorSettings.TITLE_COLOR.defaultValue().isEmpty(), "native title default");
        check(HomeTextColorSettings.SUBTITLE_COLOR.defaultValue().isEmpty(), "native subtitle default");
        check(HomeTextColorSettings.cleanColorSpec(null).isEmpty(), "null native default");
        check(HomeTextColorSettings.cleanColorSpec(" #aabbcc-001122 ").equals("#AABBCC,#001122"), "source hyphen grammar");
        check(HomeTextColorSettings.cleanColorSpec("#aabbcc，ff001122").equals("#AABBCC,#FF001122"), "source fullwidth comma");
        check(HomeTextColorSettings.cleanColorSpec("#112233,#112233").equals("#112233,#112233"), "source equal stops preserved");
        check(HomeTextColorSettings.cleanColorSpec("bad,#112233,#445566,#778899").equals("#112233,#445566"), "source filter then take two");
        check(HomeTextColorSettings.TITLE_COLOR.accepts(""), "empty means native");
        check(!HomeTextColorSettings.TITLE_COLOR.accepts("red"), "invalid rejected");
        check(!HomeTextColorSettings.TITLE_COLOR.accepts("#112233,#445566,#778899"), "third stop rejected");
        check(!HomeTextColorSettings.TITLE_COLOR.accepts("x".repeat(20)), "oversized rejected");
        values.put(HomeTextColorSettings.ENABLED.id(), true);
        values.put(HomeTextColorSettings.TITLE_COLOR.id(), "#FF112233,#00445566");
        values.put(HomeTextColorSettings.SUBTITLE_COLOR.id(), "#223344");
        check(definition.enabledIn(values), "independent activation");
        check(FeatureCatalog.search("首页文字颜色").stream().anyMatch(item -> item.id().equals(definition.id())), "search");
        for (boolean backup : new boolean[] {false, true}) {
            check(ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup)
                    .equals(schema.validate(values)), "complete config round trip");
            var old = new ConfigSchema(schema.keys().stream()
                    .filter(key -> !key.featureId().equals(HomeTextColorSettings.ID)).toList());
            var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(old, Map.of(), backup), backup);
            for (var key : HomeTextColorSettings.ALL_SETTINGS)
                check(migrated.get(key.id()).equals(key.defaultValue()), "old config default migration");
        }
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        var budget = plan.budget(HomeTextColorSettings.ID);
        check(budget.modifyingTargets() == 5 && budget.afterTargets() == 2,
                "two binding targets transferred to reviewed physical sharing, subscriptions preserved");
        check(plan.modifyingPartitions().get("home_surface_sharing") == 5,
                "visibility, two original home adapters and two colour/immersive adapters");
        check(budget.handles() == 11 && budget.ownedHandles() == 2, "complete handle budget");
        check(budget.cacheEntries() == 1 && budget.cacheBytes() == 4L * 1024 * 1024, "deferred state envelope");
        check(plan.total(FeatureBudget::cacheBytes) <= FeatureResourcePlan.MAX_CACHE_BYTES, "all declarations fit");
        System.out.println("PASS homepage colors: source grammar/native defaults, independent activation, backup/migration, catalog and 5+2 target/shared-contact-preference/4MiB declaration");
    }
}