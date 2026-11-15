package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public final class HomeExtensionSettingChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(HomeExtensionSettings.ID)).findFirst().orElseThrow();
        check(!definition.enabledIn(schema.defaults()));
        check(definition.route().equals("home-extension"));
        check(FeatureCatalog.search("首页扩展").stream().anyMatch(e -> e.id().equals(definition.id())));
        check(HomeExtensionSettings.ALL_SETTINGS.size() == HomeExtensionSettings.BY_SOURCE_KEY.size());
        for (var key : HomeExtensionSettings.ALL_SETTINGS) {
            check(key.featureId().equals(definition.id()));
            check(key.backupPolicy() == BackupPolicy.INCLUDE);
        }
        String eight = IntStream.range(0, 8).mapToObj(i -> "wxid_" + i).collect(Collectors.joining(","));
        check(HomeExtensionSettings.FAVORITE_IDS.accepts(eight));
        check(!HomeExtensionSettings.FAVORITE_IDS.accepts(eight + ",ninth"));
        check(HomeExtensionSettings.CONTACT_SELECTION.accepts(eight.replace(',', '|')));
        check(!HomeExtensionSettings.CONTACT_SELECTION.accepts(eight.replace(',', '|') + "|ninth"));
        check(!HomeExtensionSettings.CALENDAR_EFFECT_STYLE.accepts(3));
        check(!HomeExtensionSettings.PHOTO_WIDTH.accepts(29));
        check(!HomeExtensionSettings.HOME_EXTENSION_PHOTO.accepts("/sdcard/private.jpg"));
        var values = new HashMap<String,Object>(schema.defaults());
        values.put(HomeExtensionSettings.ENABLED.id(), true);
        values.put(HomeExtensionSettings.FAVORITE_IDS.id(), eight);
        values.put(HomeExtensionSettings.CALENDAR_EFFECT_STYLE.id(), 2);
        values.put(HomeExtensionSettings.HOME_EXTENSION_PHOTO.id(), "nice-media:" + "a".repeat(64) + ".video");
        values.put(HomeExtensionSettings.MUSIC_FAVORITES.id(), "[{\"title\":\"fixture\"}]");
        values.put(HomeExtensionSettings.TRANSFORMS.id(), "{\"photo\":{\"z\":2}}");
        for (boolean backup : new boolean[]{false, true}) {
            var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup);
            for (var key : HomeExtensionSettings.ALL_SETTINGS) check(values.get(key.id()).equals(restored.get(key.id())));
            check(definition.enabledIn(restored));
            var previous = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d -> !d.id().equals(definition.id())).toList());
            check(!definition.enabledIn(ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previous, Map.of(), backup), backup)));
        }
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        check(plan.total(FeatureBudget::cacheBytes) <= FeatureResourcePlan.MAX_CACHE_BYTES);
        check(definition.budget().modifyingTargets() == 2 && definition.budget().afterTargets() == 3);
        System.out.println("PASS homepage default-off/catalog, eight-contact limits, attachment safety, all-settings local/backup roundtrip and previous schema migration");
    }
}