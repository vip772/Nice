package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.MessageDetailsSettings;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** User settings survive complete backup/restore and previous-version migration. */
public final class MessageDetailsSettingChecks {
    private MessageDetailsSettingChecks() {}
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] arguments) throws Exception {
        var schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream()
                .filter(d -> d.id().equals(MessageDetailsSettings.ID)).findFirst().orElseThrow();
        var values = new HashMap<String, Object>(schema.defaults());
        check(!definition.enabledIn(values));
        check(MessageDetailsSettings.ALL_SETTINGS.size() == 14);
        for (var key : MessageDetailsSettings.ALL_SETTINGS)
            check(schema.keys().contains(key) && key.backupPolicy() == BackupPolicy.INCLUDE);
        values.put(MessageDetailsSettings.ENABLED.id(), true);
        values.put(MessageDetailsSettings.CLICK_SHOW.id(), false);
        values.put(MessageDetailsSettings.FORMAT_CONTENT.id(), true);
        values.put(MessageDetailsSettings.LIGHT_BG.id(), "#112233");
        values.put(MessageDetailsSettings.LIGHT_TEXT.id(), "#FF112233");
        values.put(MessageDetailsSettings.DARK_BG.id(), "#AABBCC");
        values.put(MessageDetailsSettings.DARK_TEXT.id(), "#DDEEFF");
        values.put(MessageDetailsSettings.FORMAT.id(), "${time} | ${type} | ${mentionedUsers}");
        values.put(MessageDetailsSettings.TIME_FORMAT.id(), "yyyy-MM-dd HH:mm:ss");
        values.put(MessageDetailsSettings.AVATAR_GAP.id(), 8);
        values.put(MessageDetailsSettings.LEFT_MARGIN.id(), -20);
        values.put(MessageDetailsSettings.RIGHT_MARGIN.id(), 72);
        values.put(MessageDetailsSettings.TEXT_SIZE.id(), 18);
        for (String position : List.of(MessageDetailsSettings.POSITION_MESSAGE_BOTTOM,
                MessageDetailsSettings.POSITION_AVATAR_ABOVE, MessageDetailsSettings.POSITION_AVATAR_BELOW)) {
            values.put(MessageDetailsSettings.POSITION.id(), position);
            check(definition.enabledIn(values));
            check(FeatureCatalog.enabled(schema, values).stream()
                    .filter(e -> e.id().equals(definition.id())).count() == 1);
            for (boolean backup : List.of(false, true)) {
                check(ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup)
                        .equals(schema.validate(values)));
                var previous = new ConfigSchema(schema.keys().stream()
                        .filter(k -> !k.featureId().equals(definition.id())).toList());
                var old = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previous, Map.of(), backup), backup);
                for (var key : MessageDetailsSettings.ALL_SETTINGS)
                    check(old.get(key.id()).equals(key.defaultValue()));
            }
        }
        check(!MessageDetailsSettings.POSITION.accepts("unknown"));
        check(!MessageDetailsSettings.LIGHT_TEXT.accepts("red"));
        check(!MessageDetailsSettings.FORMAT.accepts("x".repeat(8193)));
        check(!MessageDetailsSettings.AVATAR_GAP.accepts(65));
        check(!MessageDetailsSettings.TEXT_SIZE.accepts(0));
        for (String term : List.of("消息详情", "消息显示时间", "XML", "搜索"))
            check(FeatureCatalog.search(term).stream().anyMatch(e -> e.id().equals(definition.id())));
        System.out.println("PASS message details settings: default off, fourteen complete backup settings,"
                + " three positions, previous-version migration, capacity validation and search");
    }
}
