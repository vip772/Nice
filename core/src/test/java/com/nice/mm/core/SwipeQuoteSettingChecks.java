package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.*;

/** Actual schema, codec and catalog, including old backups without the new feature. */
public final class SwipeQuoteSettingChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(SwipeQuoteSettings.ID)).findFirst().orElseThrow();
        var values = new HashMap<String,Object>(schema.defaults());
        check(!definition.enabledIn(values));
        check(definition.route().equals("swipe-quote"));
        check(FeatureCatalog.search("快捷引用复读").stream().anyMatch(e -> e.id().equals(definition.id())));
        for (var key : SwipeQuoteSettings.ALL_SETTINGS) check(key.backupPolicy() == BackupPolicy.INCLUDE);
        for (boolean quote : new boolean[]{false,true}) for (boolean repeat : new boolean[]{false,true}) {
            values.put(SwipeQuoteSettings.QUOTE_ENABLED.id(), quote);
            values.put(SwipeQuoteSettings.REPEAT_ENABLED.id(), repeat);
            check(definition.enabledIn(values) == (quote || repeat));
            for (boolean backup : new boolean[]{false,true}) {
                var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema,values,backup),backup);
                check(restored.get(SwipeQuoteSettings.QUOTE_ENABLED.id()).equals(quote));
                check(restored.get(SwipeQuoteSettings.REPEAT_ENABLED.id()).equals(repeat));
                check(FeatureCatalog.enabled(schema,restored).stream().anyMatch(e -> e.id().equals(definition.id())) == (quote || repeat));
            }
        }
        var old = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d -> !d.id().equals(definition.id())).toList());
        for (boolean backup : new boolean[]{false,true}) {
            var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(old,Map.of(ConfigSchema.LOGGING_ENABLED.id(),true),backup),backup);
            check(!definition.enabledIn(migrated));
            check(Boolean.TRUE.equals(migrated.get(ConfigSchema.LOGGING_ENABLED.id())));
        }
        System.out.println("PASS swipe default off, two independent switches, searchable route, INCLUDE backup/persistence and prior-schema migration");
    }
}