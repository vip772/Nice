package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.*;

/** Unified metadata, persistence, migration and independent live-configuration semantics. */
public final class PinnedGroupSettingChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(PinnedGroupSettings.ID)).findFirst().orElseThrow();
        check(definition.title().equals("置顶分组") && definition.route().equals("pinned-groups"));
        check(!PinnedGroupSettings.ENABLED.defaultValue() && definition.versions().equals(Set.of(3180L)));
        check(FeatureCatalog.search("置顶分组").size() == 1 && FeatureCatalog.search("分组横栏").size() == 1);
        var config = new HashMap<String, Object>(schema.defaults());
        config.put(PinnedGroupSettings.ENABLED.id(), true);
        config.put(PinnedGroupSettings.STYLE.id(), 1);
        config.put(PinnedGroupSettings.TRANSPARENCY.id(), 79);
        config.put(PinnedGroupSettings.GROUPS.id(), "[{\"id\":\"custom_fixture\",\"name\":\"工作\",\"enabled\":true,\"members\":[\"friend\",\"room@chatroom\"]}]");
        config.put(PinnedGroupSettings.NEXT_NUMBER.id(), 18);
        for (boolean backup : new boolean[]{false, true}) {
            var decoded = ConfigCodec.decode(schema, ConfigCodec.encode(schema, config, backup), backup);
            for (var key : PinnedGroupSettings.ALL_SETTINGS) {
                check(key.backupPolicy() == BackupPolicy.INCLUDE && decoded.get(key.id()).equals(config.get(key.id())));
            }
            var oldKeys = schema.keys().stream().filter(key -> !key.featureId().equals(PinnedGroupSettings.ID)).toList();
            var previous = new ConfigSchema(oldKeys);
            var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previous, previous.defaults(), backup), backup);
            for (var key : PinnedGroupSettings.ALL_SETTINGS) check(migrated.get(key.id()).equals(key.defaultValue()));
        }
        check(!PinnedGroupSettings.STYLE.accepts(2) && !PinnedGroupSettings.TRANSPARENCY.accepts(-1) &&
                !PinnedGroupSettings.TRANSPARENCY.accepts(101) && !PinnedGroupSettings.NEXT_NUMBER.accepts(0));
        check(!PinnedGroupSettings.GROUPS.accepts("x".repeat(PinnedGroupSettings.MAX_GROUPS_CHARS + 1)));
        System.out.println("PASS pinned group default-off metadata/catalog, five complete backup settings, old Nice migration and numeric/text capacity bounds");
    }
}
