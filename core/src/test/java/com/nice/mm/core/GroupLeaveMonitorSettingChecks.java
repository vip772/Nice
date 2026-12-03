package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.GroupLeaveMonitorSettings;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Real schema/catalog round trips for the three independent membership-monitor switches. */
public final class GroupLeaveMonitorSettingChecks {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private GroupLeaveMonitorSettingChecks() { }

    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream().filter(item ->
                item.id().equals(GroupLeaveMonitorSettings.ID)).findFirst().orElseThrow();
        check(definition.settings().equals(GroupLeaveMonitorSettings.ALL_SETTINGS), "all settings registered");
        check(definition.activationSwitches().equals(GroupLeaveMonitorSettings.ACTIVATION_SWITCHES),
                "source independent activation switches");
        check(definition.versions().equals(java.util.Set.of(3180L))
                && definition.processes().equals(java.util.Set.of("com.tencent.mm")), "reviewed host boundary");
        check(FeatureCatalog.search("进退群监控").stream().anyMatch(item ->
                item.id().equals(definition.id()) && item.route().equals(GroupLeaveMonitorSettings.ROUTE)),
                "search and real route");
        for (var setting : GroupLeaveMonitorSettings.ALL_SETTINGS) {
            check(schema.keys().contains(setting), "standard schema includes " + setting.id());
            boolean operational = setting == GroupLeaveMonitorSettings.COUNT_EPOCH
                    || setting == GroupLeaveMonitorSettings.COUNT_RESET_ROOMS;
            check(setting.backupPolicy() == (operational ? BackupPolicy.EXCLUDE_EPHEMERAL : BackupPolicy.INCLUDE),
                    "user settings backed up; local callback journal excluded " + setting.id());
        }
        check(!definition.enabledIn(schema.defaults()), "default off even though join/leave reply suboptions are on");
        for (int mask = 0; mask < 8; mask++) {
            Map<String, Object> values = new HashMap<>(schema.defaults());
            for (int index = 0; index < 3; index++) values.put(
                    definition.activationSwitches().get(index).id(), (mask & (1 << index)) != 0);
            values.put(GroupLeaveMonitorSettings.LEAVE_NOTICE_TEXT.id(), "%displayName%（%userWxid%）离群");
            values.put(GroupLeaveMonitorSettings.INVITE_NOTICE_TEXT.id(), "%inviterName% → %inviteeName%：%inviteCount%");
            values.put(GroupLeaveMonitorSettings.JOIN_TEXT.id(), "[AtWx=%userWxid%] 欢迎 %userName%");
            values.put(GroupLeaveMonitorSettings.LEFT_TEXT.id(), "%groupName%：%groupNickname% 于 %time% 离群");
            values.put(GroupLeaveMonitorSettings.DELAY_SECONDS.id(), 12);
            values.put(ConfigSchema.LOGGING_ENABLED.id(), true);
            check(definition.enabledIn(values) == (mask != 0), "independent activation mask " + mask);
            for (boolean backup : new boolean[]{false, true}) {
                var bytes = ConfigCodec.encode(schema, values, backup);
                var restored = ConfigCodec.decodeCurrentOrLegacy(bytes, backup);
                check(restored.equals(schema.validate(values)), "all settings survive persistence/backup");
                check(definition.enabledIn(restored) == (mask != 0), "restored runtime activation");
                check(FeatureCatalog.enabled(schema, restored).stream().anyMatch(item ->
                        item.id().equals(definition.id())) == (mask != 0), "restored enabled catalog");
            }
        }
        var previous = new ConfigSchema(schema.keys().stream().filter(key ->
                !key.featureId().equals(GroupLeaveMonitorSettings.ID)).toList());
        for (boolean backup : new boolean[]{false, true}) {
            var restored = ConfigCodec.decodeCurrentOrLegacy(
                    ConfigCodec.encode(previous, Map.of(ConfigSchema.LOGGING_ENABLED.id(), true), backup), backup);
            check(!definition.enabledIn(restored), "old Nice settings keep new feature off");
            check(Boolean.TRUE.equals(restored.get(ConfigSchema.LOGGING_ENABLED.id())), "unrelated old settings retained");
            for (var key : definition.settings()) check(key.defaultValue().equals(restored.get(key.id())),
                    "old schema fills source defaults " + key.id());
            var bytes = ConfigCodec.encode(schema, schema.defaults(), backup);
            bytes[bytes.length - 1] ^= 1;
            try { ConfigCodec.decodeCurrentOrLegacy(bytes, backup); throw new AssertionError("corrupt import accepted"); }
            catch (IOException expected) { }
        }
        check(GroupLeaveMonitorSettings.ALL_SETTINGS.size() == 27, "25 user keys and 2 local operation keys");
        check(GroupLeaveMonitorSettings.STATE_HEADROOM_BYTES >= 0, "all state components fit the reserve");
        var oldSchema = com.nice.mm.core.config.RetiredGroupLeaveSettings.archiveSchema(schema);
        for (boolean backup : new boolean[]{false, true}) {
            var legacyMedia = new HashMap<String, Object>(oldSchema.defaults());
            legacyMedia.put(GroupLeaveMonitorSettings.JOIN_TEXT.id(), "preserved");
            legacyMedia.put(GroupLeaveMonitorSettings.DELAY_SECONDS.id(), 17);
            legacyMedia.put("group_leave_monitor.join_images", "[]");
            legacyMedia.put("group_leave_monitor.prompt_delay_ms", 600000);
            var migrated = ConfigCodec.decode(schema, ConfigCodec.encode(oldSchema, legacyMedia, backup), backup);
            check(migrated.keySet().equals(schema.defaults().keySet()), "only current schema keys survive");
            check(migrated.get(GroupLeaveMonitorSettings.JOIN_TEXT.id()).equals("preserved")
                    && migrated.get(GroupLeaveMonitorSettings.DELAY_SECONDS.id()).equals(17), "live text and overall delay preserved");
        }
        var operational = new HashMap<String, Object>(schema.defaults());
        operational.put(GroupLeaveMonitorSettings.COUNT_EPOCH.id(), "01234567-89ab-cdef-0123-456789abcdef");
        operational.put(GroupLeaveMonitorSettings.COUNT_RESET_ROOMS.id(), "g@chatroom|h@im.chatroom");
        var persisted = ConfigCodec.decode(schema, ConfigCodec.encode(schema, operational, false), false);
        check(persisted.equals(operational), "cleanup journal durably persists with configuration");
        var exported = ConfigCodec.decode(schema, ConfigCodec.encode(schema, operational, true), true);
        check(exported.equals(schema.defaults()), "backup does not import callback epochs or cleanup rooms");
        check(!GroupLeaveMonitorSettings.COUNT_EPOCH.accepts(""), "missing epoch refused");
        check(!GroupLeaveMonitorSettings.COUNT_RESET_ROOMS.accepts("g@chatroom|g@chatroom"), "duplicate cleanup room refused");
        check(!GroupLeaveMonitorSettings.COUNT_RESET_ROOMS.accepts("g@chatroom|"), "empty cleanup token refused");
        check(!GroupLeaveMonitorSettings.COUNT_RESET_ROOMS.accepts("plain-contact"), "non-room cleanup identity refused");
        check(!GroupLeaveMonitorSettings.DELAY_SECONDS.accepts(-1), "negative delay refused");
        check(!GroupLeaveMonitorSettings.ENABLED.accepts("true"), "wrong switch type refused");
        System.out.println("PASS membership monitor real schema/catalog, eight independent switch combinations, full persistence/backup, old-schema migration and corrupt/type refusal");
    }
}
