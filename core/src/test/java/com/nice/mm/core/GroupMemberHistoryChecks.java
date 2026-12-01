package com.nice.mm.core;

import com.nice.mm.core.grouphistory.GroupMemberHistoryTarget;
import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.GroupMemberHistorySettings;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** JVM behavior checks for group/member identity ordering and row anchors. */
public final class GroupMemberHistoryChecks {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void configuration() throws Exception {
        var key = GroupMemberHistorySettings.ENABLED;
        var schema = ConfigSchema.standard();
        check(schema.keys().contains(key) && !key.defaultValue() && key.backupPolicy() == BackupPolicy.INCLUDE,
                "default-off restorable setting belongs to the standard schema");
        var oldSchema = new ConfigSchema(schema.keys().stream().filter(k -> !k.equals(key)).toList());
        var oldBackup = ConfigCodec.encode(oldSchema, oldSchema.defaults(), true);
        check(Boolean.FALSE.equals(ConfigCodec.decode(schema, oldBackup, true).get(key.id())),
                "old Nice backup without the new key migrates to disabled");
        for (boolean backup : new boolean[]{false, true}) for (boolean enabled : new boolean[]{false, true}) {
            var values = new HashMap<String, Object>(schema.defaults());
            values.put(key.id(), enabled);
            values.put(ConfigSchema.LOGGING_ENABLED.id(), true);
            byte[] encoded = ConfigCodec.encode(schema, values, backup);
            var restored = ConfigCodec.decode(schema, encoded, backup);
            check(Boolean.valueOf(enabled).equals(restored.get(key.id())) &&
                    Boolean.TRUE.equals(restored.get(ConfigSchema.LOGGING_ENABLED.id())),
                    "persistence/backup preserves this switch and unrelated settings");
            check(FeatureCatalog.enabled(schema, restored).stream().anyMatch(e -> e.id().equals(key.featureId())) == enabled,
                    "restored switch controls the real enabled catalog");
            encoded[encoded.length - 1] ^= 1;
            try { ConfigCodec.decode(schema, encoded, backup); throw new AssertionError("corrupt backup accepted"); }
            catch (IOException expected) { }
            check(Boolean.valueOf(enabled).equals(restored.get(key.id())), "decode failure leaves accepted snapshot intact");
        }
        try { ConfigCodec.decode(schema, new byte[ConfigCodec.MAX_BYTES + 1], true); throw new AssertionError("oversize backup accepted"); }
        catch (IOException expected) { }
        try { schema.validate(Map.of(key.id(), "true")); throw new AssertionError("string switch accepted"); }
        catch (IllegalArgumentException expected) { }
        check(FeatureCatalog.search("历史发言记录").stream().anyMatch(e ->
                e.id().equals(key.featureId()) && e.route().equals(GroupMemberHistorySettings.ROUTE)),
                "search uses the registered history route");
        System.out.println("PASS history default-off, persistence/backup round trips, old backup migration, corrupt/oversize/type rejection and real catalogs");
    }

    public static void main(String[] args) throws Exception {
        configuration();
        Map<String, String> extras = Map.of(
                "Contact_ChatRoomId", "room@chatroom",
                "Contact_User", "member-1",
                "RoomInfo_Id", "room@chatroom");
        GroupMemberHistoryTarget target = GroupMemberHistoryTarget.resolve("room@chatroom", extras::get);
        check(target != null && target.group().equals("room@chatroom") && target.member().equals("member-1"),
                "contact chatroom identity and Contact_User priority");

        target = GroupMemberHistoryTarget.resolve("alt@im.chatroom", key -> switch (key) {
            case "Chat_User" -> "alt@im.chatroom";
            case "RoomInfo_Id" -> "member-2";
            default -> null;
        });
        check(target != null && target.group().equals("alt@im.chatroom") && target.member().equals("member-2"),
                "Chat_User fallback and member fallback ordering");
        check(GroupMemberHistoryTarget.resolve("room@chatroom", key -> key.equals("Contact_ChatRoomId") ? "person" : null) == null,
                "individual profile rejected");
        check(GroupMemberHistoryTarget.resolve("room@chatroom", key -> key.equals("Chat_User") ? "room@chatroom" : null) == null,
                "group profile without a member rejected");
        check(GroupMemberHistoryTarget.resolve("room@chatroom", key -> switch (key) {
            case "Contact_ChatRoomId" -> "room@chatroom";
            case "Contact_User" -> "room@chatroom";
            case "RoomInfo_Id" -> "member-ignored-by-source-priority";
            default -> null;
        }) == null, "source-priority group identity cannot be replaced by a later member candidate");
        check(GroupMemberHistoryTarget.resolve("room@chatroom", key -> switch (key) {
            case "Chat_User" -> "room@chatroom";
            case "Contact_User" -> "room@chatroom";
            default -> null;
        }) == null, "room id cannot act as its own member");

        check(GroupMemberHistoryTarget.isProfileId("nice_profile_id", ""), "Nice profile ID anchor");
        check(GroupMemberHistoryTarget.isProfileId("other", "ID: wxid"), "text profile ID anchor");
        check(GroupMemberHistoryTarget.isBusiness("contact_info_sns", ""), "native business row anchor");
        check(GroupMemberHistoryTarget.isBusiness("other", "设置备注"), "business title anchor");
        check(!GroupMemberHistoryTarget.isBusiness("other", "一般设置"), "unrelated preference is not an anchor");
        System.out.println("PASS group history identity ordering, invalid profiles, and native row anchors");
    }
}
