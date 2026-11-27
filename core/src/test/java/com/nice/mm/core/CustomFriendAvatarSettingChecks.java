package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.CustomFriendAvatarSettings;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Actual avatar configuration model; no Android, archive, native Hook or UI substitutes. */
public final class CustomFriendAvatarSettingChecks {
    private static final String FIRST = "nice-media:" + "a".repeat(64) + ".png";
    private static final String SECOND = "nice-media:" + "b".repeat(64) + ".png";
    private CustomFriendAvatarSettingChecks() { }
    private static void check(boolean condition) { if (!condition) throw new AssertionError(); }
    private static void rejects(Runnable action) {
        try { action.run(); throw new AssertionError("Invalid mapping accepted"); }
        catch (IllegalArgumentException expected) { /* Required rejection. */ }
    }
    public static void main(String[] args) throws Exception {
        check(CustomFriendAvatarSettings.GROUP_ROUTE.equals("avatar-extension"));
        check(CustomFriendAvatarSettings.ROUTE.equals("avatar-extension/custom-avatar"));
        check(CustomFriendAvatarSettings.ALL_SETTINGS.size() == 12);
        check(!CustomFriendAvatarSettings.ENABLED.defaultValue());
        HashSet<String> keys = new HashSet<>();
        for (var setting : CustomFriendAvatarSettings.ALL_SETTINGS) {
            check(setting.backupPolicy() == BackupPolicy.INCLUDE);
            check(setting.featureId().equals(CustomFriendAvatarSettings.ID) && keys.add(setting.id()));
            if (setting.type() == Boolean.class && setting != CustomFriendAvatarSettings.ENABLED)
                check(Boolean.TRUE.equals(setting.defaultValue()));
        }
        check(CustomFriendAvatarSettings.entries("").isEmpty());
        Map<String, String> original = Map.of("wxid_b", SECOND, "group@chatroom", FIRST);
        String encoded = CustomFriendAvatarSettings.encode(original);
        check(encoded.equals("group@chatroom\t" + FIRST + "\nwxid_b\t" + SECOND));
        check(CustomFriendAvatarSettings.entries(encoded).equals(original));
        String replaced = CustomFriendAvatarSettings.withAvatar(encoded, "wxid_b", FIRST);
        check(CustomFriendAvatarSettings.entries(replaced).get("wxid_b").equals(FIRST));
        String removed = CustomFriendAvatarSettings.withAvatar(replaced, "wxid_b", "");
        check(CustomFriendAvatarSettings.entries(removed).equals(Map.of("group@chatroom", FIRST)));
        check(CustomFriendAvatarSettings.withAvatar(removed, "absent", "").equals(removed));
        check(CustomFriendAvatarSettings.entries(encoded).equals(original));
        for (String id : List.of("", " wxid", "wxid ", "wx\tid", "wx\nid", "wx\rid", "wx\u0000id",
                "wx\u007fid", "x".repeat(513), "\ud800", "\udc00")) {
            check(!CustomFriendAvatarSettings.validId(id));
            rejects(() -> CustomFriendAvatarSettings.encode(Map.of(id, FIRST)));
        }
        check(!CustomFriendAvatarSettings.validId(null));
        check(CustomFriendAvatarSettings.validId("x".repeat(512)));
        check(CustomFriendAvatarSettings.validId("opaque/identifier@chatroom"));
        check(CustomFriendAvatarSettings.validId("wx_😀"));
        for (String bad : List.of("wxid\t" + FIRST + "\n", "wxid\t" + FIRST + "\nwxid\t" + SECOND,
                "z\t" + FIRST + "\na\t" + SECOND, "wxid\t" + FIRST + "\tvalue", "wxid " + FIRST,
                "wxid\t/sdcard/a.png", "wxid\tnice-media:" + "a".repeat(64) + ".jpg",
                "wxid\tnice-media:" + "A".repeat(64) + ".png", "wxid\t" + FIRST + "/x")) {
            check(!CustomFriendAvatarSettings.ENTRIES.accepts(bad));
            rejects(() -> CustomFriendAvatarSettings.entries(bad));
        }
        TreeMap<String, String> full = new TreeMap<>();
        for (int index = 0; index < CustomFriendAvatarSettings.MAX_AVATARS; index++)
            full.put("wxid_" + index, index % 2 == 0 ? FIRST : SECOND);
        String atLimit = CustomFriendAvatarSettings.encode(full);
        check(CustomFriendAvatarSettings.entries(atLimit).size() == 128);
        rejects(() -> CustomFriendAvatarSettings.withAvatar(atLimit, "overflow", FIRST));
        check(CustomFriendAvatarSettings.entries(CustomFriendAvatarSettings.withAvatar(atLimit, "wxid_0", SECOND)).size() == 128);
        rejects(() -> CustomFriendAvatarSettings.entries("x".repeat(128 * 594)));
        var schema = new ConfigSchema(CustomFriendAvatarSettings.ALL_SETTINGS);
        Map<String, Object> values = new LinkedHashMap<>(schema.defaults());
        values.put(CustomFriendAvatarSettings.ENTRIES.id(), atLimit);
        values.put(CustomFriendAvatarSettings.ENABLED.id(), true);
        values.put(CustomFriendAvatarSettings.CHAT.id(), false);
        values.put(CustomFriendAvatarSettings.NOTIFICATIONS.id(), false);
        for (boolean backup : new boolean[]{false, true})
            check(ConfigCodec.decode(schema, ConfigCodec.encode(schema, values, backup), backup).equals(values));
        check(ConfigCodec.decode(schema, ConfigCodec.encode(schema, Map.of(), true), true).equals(schema.defaults()));
        check(CustomFriendAvatarSettings.MAX_FILE_BYTES == 5L * 1024 * 1024);
        check(CustomFriendAvatarSettings.MAX_RAW_BYTES == 100L * 1024 * 1024);
        System.out.println("PASS avatar settings: 12 INCLUDE fields, source defaults, canonical mappings, identity validation, no-truncation 128/129 boundary, replace/remove, and config/backup round-trips");
    }
}
