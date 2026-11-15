package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.HashMap;
import java.util.Map;

public final class QuickTerminateSettingChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(QuickTerminateSettings.ID)).findFirst().orElseThrow();
        check(!definition.enabledIn(schema.defaults()));
        check(definition.title().equals(QuickTerminateSettings.TITLE));
        check(definition.route().equals(QuickTerminateSettings.ROUTE));
        check(QuickTerminateSettings.ENABLED.backupPolicy() == BackupPolicy.INCLUDE);
        for (boolean enabled : new boolean[]{false, true}) for (boolean backup : new boolean[]{false, true}) {
            var values = new HashMap<String,Object>(schema.defaults()); values.put(QuickTerminateSettings.ENABLED.id(), enabled);
            var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup);
            check(definition.enabledIn(restored) == enabled);
            check(FeatureCatalog.enabled(schema, restored).stream().filter(e -> e.id().equals(definition.id())).count() == (enabled ? 1 : 0));
        }
        var previous = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d -> !d.id().equals(definition.id())).toList());
        for (boolean backup : new boolean[]{false, true}) {
            var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previous, Map.of(), backup), backup);
            check(!definition.enabledIn(restored));
        }
        System.out.println("PASS one-key termination default-off, activation/count, local/backup roundtrip and previous schema migration");
    }
}
