package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.*;

public final class ChatUtilitySettingChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var ids = Set.of(QuickReadSettings.ID, RemoveRestrictionsSettings.ID);
        var definitions = FeatureDefinitions.all().stream().filter(d -> ids.contains(d.id())).toList();
        check(definitions.size() == 2);
        var toggles = List.of(QuickReadSettings.ENABLED, RemoveRestrictionsSettings.TYPING,
                RemoveRestrictionsSettings.CALL_MEDIA, RemoveRestrictionsSettings.FORWARD);
        for (int mask = 0; mask < 16; mask++) {
            var values = new HashMap<String,Object>(schema.defaults());
            for (int i=0;i<4;i++) values.put(toggles.get(i).id(), (mask & (1<<i)) != 0);
            check(FeatureCatalog.enabled(schema, values).stream().filter(e -> ids.contains(e.id())).count() ==
                    ((mask & 1) != 0 ? 1 : 0) + ((mask & 14) != 0 ? 1 : 0));
            for (boolean backup : new boolean[]{false,true}) {
                var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema,values,backup),backup);
                for (var toggle : toggles) {
                    check(toggle.backupPolicy()==BackupPolicy.INCLUDE && !toggle.defaultValue());
                    check(restored.get(toggle.id()).equals(values.get(toggle.id())));
                }
            }
        }
        var old = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d -> !ids.contains(d.id())).toList());
        var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(old,Map.of(),true),true);
        for (var definition:definitions) check(!definition.enabledIn(migrated));
        check(FeatureCatalog.search("快捷已读").size()==1);
        for(String text:List.of("移除拦截","正在输入","移除通话媒体限制","移除转发限制"))
            check(FeatureCatalog.search(text).stream().anyMatch(e->e.id().equals(RemoveRestrictionsSettings.ID)));
        check(schema.keys().stream().noneMatch(k -> k.featureId().equals(QuickReadSettings.ID) && k.id().contains("plus")));
        System.out.println("PASS two features/four independent default-off switches, 16 states, complete local/backup restore, legacy migration, search and no plus-menu setting");
    }
}
