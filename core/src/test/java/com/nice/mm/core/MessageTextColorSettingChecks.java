package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureResourcePlan;
import com.nice.mm.core.feature.MessageTextColorSettings;
import java.util.HashMap;
import java.util.Map;

/** Message text colour settings and resource declaration regression. */
public final class MessageTextColorSettingChecks {
    private MessageTextColorSettingChecks() { }
    private static void check(boolean value, String label) { if (!value) throw new AssertionError(label); }

    public static void main(String[] arguments) throws Exception {
        ConfigSchema schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream()
                .filter(item -> item.id().equals(MessageTextColorSettings.ID)).findFirst().orElseThrow();
        var values = new HashMap<String, Object>(schema.defaults());
        check(!definition.enabledIn(values), "default disabled");
        check(definition.route().equals(MessageTextColorSettings.ROUTE), "route");
        check(MessageTextColorSettings.ALL_SETTINGS.size() == 5, "five settings");
        for (var key : MessageTextColorSettings.ALL_SETTINGS)
            check(schema.keys().contains(key) && key.backupPolicy() == BackupPolicy.INCLUDE
                    && key.featureId().equals(MessageTextColorSettings.ID), "complete backup");

        values.put(MessageTextColorSettings.ENABLED.id(), true);
        values.put(MessageTextColorSettings.LEFT_LIGHT.id(), "#112233,#445566");
        values.put(MessageTextColorSettings.RIGHT_LIGHT.id(), "#778899");
        values.put(MessageTextColorSettings.LEFT_DARK.id(), "#FF102030,#FF405060");
        values.put(MessageTextColorSettings.RIGHT_DARK.id(), "#AABBCCDD");
        check(definition.enabledIn(values), "enabled");
        check(FeatureCatalog.search("消息文本颜色").stream().anyMatch(item -> item.id().equals(definition.id())), "catalog search");
        check(FeatureCatalog.search("文本颜色").stream().anyMatch(item -> item.id().equals(definition.id())), "group search");
        check(MessageTextColorSettings.cleanColor(" 1122aa ").equals("#1122AA"), "six digit normalization");
        check(MessageTextColorSettings.cleanColor("#ff112233").equals("#FF112233"), "eight digit normalization");
        check(MessageTextColorSettings.cleanColorSpec("#112233,#112233").equals("#112233"), "duplicate collapse");
        check(MessageTextColorSettings.cleanColorSpec("#112233,#445566,invalid").equals("#112233,#445566"), "bounded pair");
        check(MessageTextColorSettings.cleanColorSpec("red").isEmpty(), "invalid colour");
        check(!MessageTextColorSettings.LEFT_LIGHT.accepts("red"), "invalid setting rejected");
        check(!MessageTextColorSettings.LEFT_LIGHT.accepts("#112233,#445566,#778899"), "too many stops rejected");
        check(!MessageTextColorSettings.LEFT_LIGHT.accepts("#112233" + "x".repeat(14)), "oversized value rejected");

        for (boolean backup : new boolean[] {false, true}) {
            check(ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup)
                    .equals(schema.validate(values)), "round trip");
            var previous = new ConfigSchema(schema.keys().stream()
                    .filter(key -> !key.featureId().equals(MessageTextColorSettings.ID)).toList());
            var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previous, Map.of(), backup), backup);
            for (var key : MessageTextColorSettings.ALL_SETTINGS)
                check(migrated.get(key.id()).equals(key.defaultValue()), "migration default");
        }
        var budget = new FeatureResourcePlan(FeatureDefinitions.all());
        check(budget.budget(MessageTextColorSettings.ID).cacheBytes() == MessageTextColorSettings.STATE_BYTES,
                "state budget");
                check(budget.budget(MessageTextColorSettings.ID).handles() == 5
                && budget.budget(MessageTextColorSettings.ID).afterTargets() == 2
                && budget.budget(MessageTextColorSettings.ID).ownedHandles() == 3,
                "lifecycle budget");
        System.out.println("PASS message text colour settings: default off, five INCLUDE settings, normalization, backup/migration, catalog and declared budget");
    }
}
