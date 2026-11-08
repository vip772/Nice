package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.FeatureCatalog;
import java.io.IOException;
import java.util.Map;

public final class UiFoundationChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        check(ConfigSchema.standard().keys().isEmpty());
        check(FeatureCatalog.all().isEmpty() && FeatureCatalog.search("亮屏").isEmpty());
        for (boolean backup : new boolean[] {true, false}) {
            byte[] old = ConfigCodec.encode(ConfigSchema.legacy(), Map.of("keep_screen_on.enabled", true), backup);
            check(ConfigCodec.decodeCurrentOrLegacy(old, backup).isEmpty());
            byte[] current = ConfigCodec.encode(ConfigSchema.standard(), Map.of(), backup);
            check(ConfigCodec.decodeCurrentOrLegacy(current, backup).isEmpty());
            old[10] ^= 1;
            boolean rejected = false;
            try { ConfigCodec.decodeCurrentOrLegacy(old, backup); } catch (IOException expected) { rejected = true; }
            check(rejected);
        }
        boolean rejected = false;
        ConfigSchema unknown = new ConfigSchema(java.util.List.of(new SettingKey<>("unknown", "test", Boolean.class,
                false, 1, BackupPolicy.INCLUDE, value -> true)));
        try { ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(unknown, Map.of(), true), true); }
        catch (IOException expected) { rejected = true; }
        check(rejected);
        System.out.println("PASS: removed features/toggles absent, explicit legacy migration, corrupted/unknown backup rejection, empty search catalog");
    }
}