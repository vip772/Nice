package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.SnsFakeSettings;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Three independent default-off settings, search and full backup/migration coverage. */
public final class SnsFakeSettingChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var same = com.nice.mm.core.feature.FeatureRegistry.class.getDeclaredMethod("sameInstallation",
                com.nice.mm.core.feature.FeatureDefinition.class, Map.class, Map.class);
        same.setAccessible(true);
        for (var definition : FeatureDefinitions.all()) {
            if (!SnsFakeSettings.owns(definition.id())) continue;
            var before = new HashMap<String,Object>();
            for (var key : definition.settings()) before.put(key.id(), key.defaultValue());
            var after = new HashMap<>(before);
            var keys = SnsFakeSettings.keys(definition.id());
            for (int round = 0; round < 20; round++) {
                after.put(keys.records().id(), "{" + round + "}");
                check((Boolean) same.invoke(null, definition, after, before));
                check((Boolean) same.invoke(null, definition, before, after));
            }
            after.put(keys.enabled().id(), true);
            check(!(Boolean) same.invoke(null, definition, after, before));
            after.put(keys.enabled().id(), false);
            after.put(keys.clear().id(), 1);
            check(!(Boolean) same.invoke(null, definition, after, before));
        }
        check(SnsFakeSettings.menuText("伪集赞[" + "N]", "伪集赞").equals("伪集赞"));
        var schema = ConfigSchema.standard();
        var ids = Set.of(SnsFakeSettings.LIKE_ID, SnsFakeSettings.COMMENT_ID, SnsFakeSettings.FORWARD_ID);
        check(FeatureDefinitions.all().stream().filter(d -> ids.contains(d.id())).count() == 3);
        for (String id : ids) {
            var d = FeatureDefinitions.all().stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
            check(d.enabled().defaultValue().equals(false));
            check(FeatureCatalog.search(d.title()).stream().anyMatch(x -> x.id().equals(id)));
            for (var key : d.settings()) check(key.backupPolicy() == BackupPolicy.INCLUDE);
        }
        var config = new HashMap<String,Object>(schema.defaults());
        config.put(SnsFakeSettings.LIKE_ENABLED.id(), true);
        config.put(SnsFakeSettings.LIKE_AUTO_SELECT_COUNT.id(), 50);
        config.put(SnsFakeSettings.LIKE_EXCLUDED_IDS.id(), "[\"wxid_a\"]");
        config.put(SnsFakeSettings.LIKE_ENTRIES.id(), "{\"account\":{\"post\":{\"likes\":[]}}}");
        config.put(SnsFakeSettings.COMMENT_CONTENTS.id(), "[\"你好\"]");
        config.put(SnsFakeSettings.FORWARD_IDS.id(), "{\"account\":[\"1\"]}");
        for (boolean backup : new boolean[]{true,false}) {
            var restored = ConfigCodec.decode(ConfigSchema.standard(), ConfigCodec.encode(schema, config, backup), backup);
            check(restored.equals(config));
            var oldKeys = schema.keys().stream().filter(k -> !ids.contains(k.featureId())).toList();
            var old = new ConfigSchema(oldKeys);
            check(ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(old, old.defaults(), backup), backup).equals(schema.defaults()));
        }
        check(SnsFakeSettings.LIKE_AUTO_SELECT_COUNT.accepts(Integer.MAX_VALUE));
        check(!SnsFakeSettings.LIKE_AUTO_SELECT_COUNT.accepts(0));
        System.out.println("PASS: three SNS fake features default off, searchable, independent, fully backed up and migrated");
    }
}
