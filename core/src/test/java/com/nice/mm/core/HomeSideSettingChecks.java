package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;

import java.util.*;

/** Real schema, codec and metadata tests, including unrelated-owner preservation. */
public final class HomeSideSettingChecks {
    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }

    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        for (String id : List.of(HomeSidePanelSettings.ID, ImmersiveSettings.ID)) {
            var definition =
                    FeatureDefinitions.all().stream()
                            .filter(item -> item.id().equals(id))
                            .findFirst()
                            .orElseThrow();
            check(!definition.enabledIn(schema.defaults()));
            check(
                    FeatureCatalog.search(definition.title()).stream()
                            .anyMatch(item -> item.id().equals(id)));
            for (var key : definition.settings())
                check(key.featureId().equals(id) && key.backupPolicy() == BackupPolicy.INCLUDE);
        }
        check(!HomeSidePanelSettings.BACKGROUND.accepts("/sdcard/private.jpg"));
        check(!HomeSidePanelSettings.PANEL_OPACITY.accepts("NaN"));
        check(!HomeSidePanelSettings.PANEL_OPACITY.accepts("1.01"));
        String signature = "你".repeat(119) + "😀";
        String limited = HomeSidePanelSettings.limitSignature(signature);
        check(limited.length() == 119 && !Character.isSurrogate(limited.charAt(limited.length() - 1)));
        var signatureValues = new HashMap<String, Object>(schema.defaults());
        signatureValues.put(HomeSidePanelSettings.SIGNATURE.id(), limited);
        var signatureRoundTrip = ConfigCodec.decode(schema,
                ConfigCodec.encode(schema, signatureValues, true), true);
        check(limited.equals(signatureRoundTrip.get(HomeSidePanelSettings.SIGNATURE.id())));
        check(HomeSidePanelSettings.limitSignature("😀".repeat(60)).codePointCount(0, 120) == 60);
        check(!ImmersiveSettings.WECHAT_OPACITY.accepts("0.09"));
        var values = new HashMap<String, Object>(schema.defaults());
        values.put(HomeSidePanelSettings.ENABLE.id(), true);
        values.put(ImmersiveSettings.ENABLE.id(), true);
        values.put(HomeSidePanelSettings.WEATHER_CITY.id(), "独立侧屏城市");
        values.put(HomeSidePanelSettings.PHOTO.id(), "nice-media:" + "b".repeat(64) + ".video");
        values.put(ImmersiveSettings.WECHAT.id(), "nice-media:" + "c".repeat(64) + ".png");
        values.put(HomeExtensionSettings.WEATHER_CITY.id(), "已有首页城市");
        for (boolean backup : new boolean[] {false, true}) {
            var restored =
                    ConfigCodec.decodeCurrentOrLegacy(
                            ConfigCodec.encode(schema, values, backup), backup);
            for (var definition : FeatureDefinitions.all())
                for (var key : definition.settings())
                    if (key.backupPolicy() == BackupPolicy.INCLUDE)
                        check(Objects.equals(restored.get(key.id()), values.get(key.id())));
            check(restored.get(HomeExtensionSettings.WEATHER_CITY.id()).equals("已有首页城市"));
        }
        var previous =
                FeatureDefinitions.schema(
                        FeatureDefinitions.all().stream()
                                .filter(
                                        item ->
                                                !List.of(
                                                                HomeSidePanelSettings.ID,
                                                                ImmersiveSettings.ID)
                                                        .contains(item.id()))
                                .toList());
        var migrated =
                ConfigCodec.decodeCurrentOrLegacy(
                        ConfigCodec.encode(previous, Map.of(), true), true);
        check(Boolean.FALSE.equals(migrated.get(HomeSidePanelSettings.ENABLE.id())));
        check(Boolean.FALSE.equals(migrated.get(ImmersiveSettings.ENABLE.id())));
        System.out.println(
                "PASS side/immersive default-off, unique metadata, finite numeric limits, full"
                    + " backup/local roundtrip, old-schema migration and independent home weather");
    }
}
