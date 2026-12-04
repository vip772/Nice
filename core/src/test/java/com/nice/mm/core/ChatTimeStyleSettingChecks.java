package com.nice.mm.core;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.*;
public final class ChatTimeStyleSettingChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var feature = FeatureDefinitions.all().stream().filter(d -> d.id().equals(ChatTimeStyleSettings.ID)).findFirst().orElseThrow();
        check(!feature.enabledIn(schema.defaults()));
        check(!ChatTimeStyleSettings.ENABLED.defaultValue());
        check(feature.activationSwitches().equals(List.of(ChatTimeStyleSettings.ENABLED)));
        for (String mode : List.of("original", "custom", "hidden")) {
            for (boolean enabled : List.of(false, true)) {
                var values = new HashMap<String,Object>(schema.defaults());
                values.put(ChatTimeStyleSettings.MODE.id(), mode);
                values.put(ChatTimeStyleSettings.FORMAT.id(), "yyyy年MM月dd日 HH:mm:ss");
                values.put(ChatTimeStyleSettings.ENABLED.id(), enabled);
                check(feature.enabledIn(values) == enabled);
                check(feature.requiresInstallation(values) == enabled);
                for (boolean backup : List.of(false, true)) {
                    var restored = ConfigCodec.decode(schema, ConfigCodec.encode(schema, values, backup), backup);
                    for (var key : ChatTimeStyleSettings.ALL_SETTINGS) {
                        check(key.backupPolicy() == BackupPolicy.INCLUDE);
                        check(restored.get(key.id()).equals(values.get(key.id())));
                    }
                    check(FeatureCatalog.enabled(schema, restored).stream().anyMatch(e -> e.id().equals(feature.id())) == enabled);
                    // Updating the switch alone preserves the saved style on disable and reopen.
                    var toggled = new HashMap<String,Object>(restored);
                    toggled.put(ChatTimeStyleSettings.ENABLED.id(), !enabled);
                    var reopened = ConfigCodec.decode(schema, ConfigCodec.encode(schema, toggled, backup), backup);
                    check(reopened.get(ChatTimeStyleSettings.MODE.id()).equals(mode));
                    check(reopened.get(ChatTimeStyleSettings.FORMAT.id()).equals(values.get(ChatTimeStyleSettings.FORMAT.id())));
                    check(feature.enabledIn(reopened) == !enabled);
                }
            }
        }
        var old = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d -> !d.id().equals(feature.id())).toList());
        var migrated = ConfigCodec.decode(schema, ConfigCodec.encode(old, Map.of(), true), true);
        for (var key : ChatTimeStyleSettings.ALL_SETTINGS) check(migrated.get(key.id()).equals(key.defaultValue()));
        check(FeatureCatalog.search("系统时间样式").stream().anyMatch(e -> e.route().equals(ChatTimeStyleSettings.ROUTE)));
        check(ChatTimeStyleSettings.FORMAT.accepts("invalid pattern ["));
        check(!ChatTimeStyleSettings.MODE.accepts("all_messages"));
        check(!ChatTimeStyleSettings.FORMAT.accepts("y".repeat(257)));
        System.out.println("PASS system time style independent default-off switch x three modes, preserved style, complete backup/restore, old backup defaults, validation and catalog");
    }
}
