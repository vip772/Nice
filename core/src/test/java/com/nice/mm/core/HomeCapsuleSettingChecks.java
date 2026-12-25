package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.HashMap;
import java.util.Map;

public final class HomeCapsuleSettingChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(HomeCapsuleSettings.ID)).findFirst().orElseThrow();
        check(definition.category() == FeatureCategory.APPEARANCE);
        check(!definition.enabledIn(schema.defaults()));
        check(FeatureCatalog.search(HomeCapsuleSettings.TITLE).size() == 1);
        check(FeatureCatalog.search(HomeCapsuleSettings.TITLE).get(0).route().equals(HomeCapsuleSettings.ROUTE));
        check(HomeCapsuleSettings.TITLE.equals("首页列表样式"));
        check(HomeCapsuleSettings.ID.equals("home_capsule_list"));
        check(schema.defaults().get(HomeCapsuleSettings.STYLE.id()).equals(HomeCapsuleSettings.CAPSULE));
        check(schema.defaults().get(HomeCapsuleSettings.SHADOW.id()).equals(2));
        check(schema.defaults().get(HomeCapsuleSettings.GLASS.id()).equals(false));
        for (int invalid : new int[]{-1, 5}) {
            var values = new HashMap<String, Object>(schema.defaults());
            values.put(HomeCapsuleSettings.SHADOW.id(), invalid);
            try { ConfigCodec.encode(schema, values, false); throw new AssertionError("invalid shadow accepted"); }
            catch (IllegalArgumentException expected) { }
        }
        for (boolean enabled : new boolean[]{false, true}) for (boolean backup : new boolean[]{false, true}) for (int style : new int[]{0, 1}) {
            var input = new HashMap<String, Object>(schema.defaults());
            input.put(HomeCapsuleSettings.ENABLED.id(), enabled);
            input.put(HomeCapsuleSettings.STYLE.id(), style);
            input.put(HomeCapsuleSettings.SHADOW.id(), 4);
            input.put(HomeCapsuleSettings.GLASS.id(), true);
            var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, input, backup), backup);
            check(definition.enabledIn(restored) == enabled);
            check(restored.get(HomeCapsuleSettings.STYLE.id()).equals(style));
            check(restored.get(HomeCapsuleSettings.SHADOW.id()).equals(4));
            check(restored.get(HomeCapsuleSettings.GLASS.id()).equals(true));
            for (var other : FeatureDefinitions.all()) if (!other.id().equals(definition.id()))
                check(other.enabledIn(restored) == other.enabled().defaultValue());
        }
        for (int invalid : new int[]{-1, 2}) {
            var input = new HashMap<String, Object>(schema.defaults());
            input.put(HomeCapsuleSettings.STYLE.id(), invalid);
            try { ConfigCodec.encode(schema, input, false); throw new AssertionError("invalid style accepted"); }
            catch (IllegalArgumentException expected) { }
        }
        var previous = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d -> !d.id().equals(definition.id())).toList());
        check(!definition.enabledIn(ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previous, Map.of(), false), false)));
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
                var budget = plan.budget(HomeCapsuleSettings.ID);
        check(budget.modifyingTargets() == 0 && budget.handles() == 4 && budget.ownedHandles() == 1);
        check(budget.afterTargets() == 1 && budget.taskSlots() == 0 && budget.capabilityLeases() == 0);
        check(budget.cacheBytes() == HomeCapsuleSettings.STATE_BYTES && budget.cacheEntries() == 1);
        check(plan.modifyingPartitions().get("home_surface_sharing") == 5);
        check(FeatureResourcePlan.MAX_CACHE_BYTES - plan.total(FeatureBudget::cacheBytes) == 8L * 1024);
        System.out.println("PASS homepage capsule defaults/catalog/backup/legacy/independence and bounded declaration");
    }
}
