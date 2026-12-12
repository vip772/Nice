package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.*;

/** Production schema/codec and process latch; no Android display simulation. */
public final class DpiSettingChecks {
    private static int assertions;
    private static void check(boolean condition, String label) { assertions++; if (!condition) throw new AssertionError(label); }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(DpiSettings.ID)).findFirst().orElseThrow();
        check(definition.category() == FeatureCategory.ADVANCED && definition.route().equals(DpiSettings.ROUTE), "Catalog route/category");
        check(!definition.enabledIn(schema.defaults()) && schema.defaults().get(DpiSettings.DPI.id()).equals(400), "Default off/400");
        // Existing 16 targets plus full-screen and half-screen AppBrand window metrics.
        check(definition.budget().equals(new FeatureBudget(18,18,0,0,0,0,0,0,0,0)), "18 hook/handle envelope only");
        check(definition.resourceLimit() == 18, "Resource limit matches all 18 density targets");
        check(DpiSettings.PROCESSES.size() == 11 && DpiSettings.childProcess("com.tencent.mm:appbrand4")
                && !DpiSettings.childProcess("com.tencent.mm:push") && !DpiSettings.childProcess("com.tencent.mm")
                && !DpiSettings.childProcess("com.other.app"), "Exact process isolation");
        for (int dpi : new int[]{120, 160, 320, 400, 480, 960}) for (boolean backup : new boolean[]{false,true}) {
            var values = new TreeMap<String,Object>(schema.defaults());
            values.put(DpiSettings.ENABLED.id(), true); values.put(DpiSettings.DPI.id(), dpi);
            byte[] bytes = ConfigCodec.encode(schema, values, backup);
            var restored = ConfigCodec.decodeCurrentOrLegacy(bytes, backup);
            check(restored.get(DpiSettings.DPI.id()).equals(dpi) && Boolean.TRUE.equals(restored.get(DpiSettings.ENABLED.id())), "Roundtrip/backup");
            check(FeatureCatalog.enabled(schema, restored).stream().filter(e -> e.id().equals(DpiSettings.ID)).count() == 1, "Enabled exactly once");
            var latch = new DpiProcessConfiguration(); var running = new TreeMap<>(restored); latch.latch(running);
            for (int edit = 0; edit < 20; edit++) {
                running.put(DpiSettings.ENABLED.id(), edit % 2 == 0); running.put(DpiSettings.DPI.id(), edit % 2 == 0 ? 120 : 960);
                latch.latch(running);
                check(Boolean.TRUE.equals(running.get(DpiSettings.ENABLED.id())) && running.get(DpiSettings.DPI.id()).equals(dpi), "Running process remains latched");
            }
            values.put(DpiSettings.ENABLED.id(), false);
            var nextProcess = new DpiProcessConfiguration(); nextProcess.latch(values);
            check(Boolean.FALSE.equals(values.get(DpiSettings.ENABLED.id())) && values.get(DpiSettings.DPI.id()).equals(dpi), "Restart applies off, keeps DPI");
            bytes[0] ^= 1;
            try { ConfigCodec.decodeCurrentOrLegacy(bytes, backup); throw new AssertionError("Corrupt accepted"); }
            catch (java.io.IOException expected) { check(true, "Corrupt rejected"); }
        }
        var oldSchema = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d -> !d.id().equals(DpiSettings.ID)).toList());
        for (boolean backup : new boolean[]{false,true}) {
            var old = ConfigCodec.encode(oldSchema, Map.of(ConfigSchema.LOGGING_ENABLED.id(), true), backup);
            var migrated = ConfigCodec.decodeCurrentOrLegacy(old, backup);
            check(Boolean.FALSE.equals(migrated.get(DpiSettings.ENABLED.id())) && migrated.get(DpiSettings.DPI.id()).equals(400), "Old config defaults off/400");
        }
        for (Object invalid : new Object[]{119,961,-1,0,"400",400L}) {
            var values = new TreeMap<String,Object>(schema.defaults()); values.put(DpiSettings.DPI.id(),invalid);
            try { schema.validate(values); throw new AssertionError("Invalid DPI accepted"); }
            catch (IllegalArgumentException expected) { check(true, "Invalid rejected"); }
        }
        var disabled = new TreeMap<String,Object>(schema.defaults()); var latch = new DpiProcessConfiguration(); latch.latch(disabled);
        disabled.put(DpiSettings.ENABLED.id(),true); latch.latch(disabled);
        check(Boolean.FALSE.equals(disabled.get(DpiSettings.ENABLED.id())), "Disabled process requires restart to enable");
        System.out.println("PASS DPI schema/backup/migration/invalid rejection/process restart latch: " + assertions + " assertions");
    }
}
