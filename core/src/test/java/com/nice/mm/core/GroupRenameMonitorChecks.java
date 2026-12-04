package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureBudget;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureResourcePlan;
import com.nice.mm.core.feature.GroupRenameMonitorSettings;
import com.nice.mm.core.grouprename.GroupRenameConfig;
import com.nice.mm.core.grouprename.GroupRenameMonitor;
import com.nice.mm.core.grouprename.GroupRenameSnapshot;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Source-semantic rename detection, bounded config and Nice restore/catalog behavior. */
public final class GroupRenameMonitorChecks {
    private static final String ROOM = "room@chatroom";
    private static final String ALICE = "wxid_alice";
    private static final String BOB = "wxid_bob";

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void rejects(Runnable action, String message) {
        try { action.run(); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError(message);
    }

    private static void settingsAndBackup() throws Exception {
        ConfigSchema schema = ConfigSchema.standard();
        Map<String, Object> defaults = schema.defaults();
        for (var key : GroupRenameMonitorSettings.ACTIVATION_SWITCHES) {
            check(Boolean.FALSE.equals(defaults.get(key.id())), "feature switches default off: " + key.id());
            check(key.backupPolicy() == BackupPolicy.INCLUDE, "user settings participate in backup");
        }
        check(schema.keys().containsAll(GroupRenameMonitorSettings.ALL_SETTINGS), "all settings registered once in standard schema");
        var entry = FeatureCatalog.search("改名监控").stream()
                .filter(candidate -> candidate.id().equals(GroupRenameMonitorSettings.ID)).findFirst().orElseThrow();
        check(entry.route().equals(GroupRenameMonitorSettings.ROUTE), "catalog search resolves Nice route");
        check(FeatureCatalog.enabled(schema, defaults).stream().noneMatch(item -> item.id().equals(GroupRenameMonitorSettings.ID)),
                "both features start disabled");

        Map<String, Object> values = new java.util.HashMap<>(defaults);
        values.put(GroupRenameMonitorSettings.NOTICE_ENABLE.id(), true);
        values.put(GroupRenameMonitorSettings.NOTICE_GROUPS.id(), ROOM);
        values.put(GroupRenameMonitorSettings.LISTEN_GROUPS.id(), ROOM);
        values.put(GroupRenameMonitorSettings.TEMPLATES.id(), GroupRenameConfig.encodeTemplates(List.of(
                new GroupRenameConfig.Template("template-1", "模板", true, 12, "both", "card_first", "文本", "标题", "描述"))));
        values.put(GroupRenameMonitorSettings.GROUP_RULES.id(), GroupRenameConfig.encodeRules(List.of(
                new GroupRenameConfig.Rule(ROOM, "群聊", "template-1", "global", "text_first", null, null, null))));
        for (boolean backup : new boolean[]{false, true}) {
            for (boolean notice : new boolean[]{false, true}) {
                for (boolean send : new boolean[]{false, true}) {
                    var toggled = new java.util.HashMap<>(values);
                    toggled.put(GroupRenameMonitorSettings.NOTICE_ENABLE.id(), notice);
                    toggled.put(GroupRenameMonitorSettings.SEND_ENABLE.id(), send);
                    var restored = ConfigCodec.decode(schema, ConfigCodec.encode(schema, toggled, backup), backup);
                    check(restored.get(GroupRenameMonitorSettings.NOTICE_ENABLE.id()).equals(notice)
                            && restored.get(GroupRenameMonitorSettings.SEND_ENABLE.id()).equals(send),
                            "notice and send switches remain independent in all four combinations");
                    for (var key : GroupRenameMonitorSettings.ALL_SETTINGS) {
                        check(restored.get(key.id()).equals(toggled.get(key.id())),
                                "hiding either editor preserves its saved settings: " + key.id());
                    }
                    check(FeatureCatalog.enabled(schema, restored).stream().anyMatch(item ->
                            item.id().equals(GroupRenameMonitorSettings.ID)) == (notice || send),
                            "catalog counts one feature when either independent switch is on");
                }
            }
            byte[] encoded = ConfigCodec.encode(schema, values, backup);
            Map<String, Object> decoded = ConfigCodec.decode(schema, encoded, backup);
            check(Boolean.TRUE.equals(decoded.get(GroupRenameMonitorSettings.NOTICE_ENABLE.id())), "config round trip preserves activation");
            check(decoded.get(GroupRenameMonitorSettings.TEMPLATES.id()).equals(values.get(GroupRenameMonitorSettings.TEMPLATES.id())),
                    "template data round trips for local and backup forms");
            check(decoded.get(GroupRenameMonitorSettings.GROUP_RULES.id()).equals(values.get(GroupRenameMonitorSettings.GROUP_RULES.id())),
                    "per-group binding and inherited values round trip");
            byte[] corrupt = encoded.clone();
            corrupt[corrupt.length - 1] ^= 1;
            try { ConfigCodec.decode(schema, corrupt, backup); throw new AssertionError("corrupt config accepted"); }
            catch (IOException expected) { }
        }
        Set<String> featureKeys = GroupRenameMonitorSettings.ALL_SETTINGS.stream().map(key -> key.id()).collect(java.util.stream.Collectors.toSet());
        ConfigSchema previous = new ConfigSchema(schema.keys().stream().filter(key -> !featureKeys.contains(key.id())).toList());
        Map<String, Object> migrated = ConfigCodec.decode(schema, ConfigCodec.encode(previous, previous.defaults(), true), true);
        check(Boolean.FALSE.equals(migrated.get(GroupRenameMonitorSettings.NOTICE_ENABLE.id()))
                && Boolean.FALSE.equals(migrated.get(GroupRenameMonitorSettings.SEND_ENABLE.id())),
                "older Nice backup migrates safely to default-off");
        var budget = new FeatureResourcePlan(FeatureDefinitions.all()).budget(GroupRenameMonitorSettings.ID);
        check(budget.ownedHandles() == 2 && budget.taskSlots() == 0 && budget.afterTargets() == 6
                && budget.cacheBytes() == GroupRenameMonitorSettings.STATE_BYTES,
                "declared resources match runtime owner, six observers, bounded lane and state weight");
        System.out.println("PASS group rename config/schema/catalog/local+backup/old migration/declared budget");
    }

    private static void configCodec() {
        String ids = " room@chatroom | room2@im.chatroom,room@chatroom ";
        check(GroupRenameConfig.groups(ids).equals(new LinkedHashSet<>(List.of("room@chatroom", "room2@im.chatroom"))),
                "source group-list separators, trimming and duplicate behavior");
        rejects(() -> GroupRenameConfig.groups("friend-wxid"), "non-group IDs are refused");
        rejects(() -> GroupRenameConfig.templates("v1\\ninvalid"), "malformed template records rejected");
        rejects(() -> GroupRenameConfig.rules(GroupRenameConfig.encodeRules(List.of(
                new GroupRenameConfig.Rule("friend-wxid", "", "", "global", "text_first", null, null, null)))),
                "malformed group bindings rejected");
        var template = new GroupRenameConfig.Template("t", "n", true, 600, "card", "card_first", "", "title", "desc");
        check(GroupRenameConfig.templates(GroupRenameConfig.encodeTemplates(List.of(template))).equals(List.of(template)),
                "empty text overrides remain distinct from inherited null");
        rejects(() -> new GroupRenameConfig.Template("t", "n", true, 601, "text", "text_first", "", "", ""),
                "delay capacity is enforced");
        rejects(() -> new GroupRenameConfig.Template("t", "n", true, 0, "none", "text_first", "", "", ""),
                "prompt type is validated");
        rejects(() -> GroupRenameConfig.encodeTemplates(java.util.Collections.nCopies(GroupRenameConfig.MAX_TEMPLATES + 1, template)),
                "template count is bounded");
        System.out.println("PASS group rename configuration validation, round-trip semantics and capacity refusal");
    }

    private static void precedenceAndActivation() {
        var global = new GroupRenameConfig.Delivery(true, 12, "both", "card_first", "global text", "global title", "global desc");
        var group = new GroupRenameConfig.Rule(ROOM, "", "missing", "text", "text_first", "", null, "group desc");
        var selected = GroupRenameConfig.resolve(global, group, null);
        check(selected.delaySeconds() == 12 && selected.promptType().equals("text") && selected.text().isEmpty()
                && selected.cardTitle().equals("global title") && selected.cardDesc().equals("group desc"), "group overrides and missing-template fallback");
        var inherited = new GroupRenameConfig.Rule(ROOM, "", "", "global", "text_first", null, null, null);
        check(GroupRenameConfig.resolve(global, inherited, null).equals(global), "global type also inherits both order");
        for (String type : List.of("text", "card", "both")) for (String order : List.of("text_first", "card_first")) {
            var template = new GroupRenameConfig.Template("id", "t", false, 600, type, order, "template text", "", "template desc");
            var bound = GroupRenameConfig.resolve(global, group, template);
            check(!bound.enabled() && bound.delaySeconds() == 600 && bound.promptType().equals(type)
                    && bound.bothOrder().equals(order) && bound.text().equals("template text") && bound.cardTitle().isEmpty(),
                    "bound template fully wins; disabled template suppresses sending");
        }
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(GroupRenameMonitorSettings.ID)).findFirst().orElseThrow();
        for (boolean notice : new boolean[]{false, true}) for (boolean send : new boolean[]{false, true}) {
            var values = new java.util.HashMap<>(ConfigSchema.standard().defaults());
            values.put(GroupRenameMonitorSettings.NOTICE_ENABLE.id(), notice);
            values.put(GroupRenameMonitorSettings.SEND_ENABLE.id(), send);
            check(definition.enabledIn(values) == (notice || send), "four independent switch combinations");
        }
        System.out.println("PASS source template/group/global precedence, null vs empty, all send modes/orders and four activation combinations");
    }
    private static void snapshotDecode() {
        byte[] members = concat(member(ALICE, "Alice Old"), member(BOB, "wxid_bob"));
        GroupRenameSnapshot snapshot = GroupRenameSnapshot.parse(ALICE + ";" + BOB, "", members);
        check(snapshot.members().equals(new LinkedHashSet<>(List.of(ALICE, BOB))), "memberlist identity order retained");
        check(snapshot.names().get(ALICE).equals("Alice Old") && snapshot.names().get(BOB).isEmpty(),
                "roomdata nicknames and ID-as-empty normalization match source");
        GroupRenameSnapshot fallback = GroupRenameSnapshot.parse(ALICE + ";" + BOB, "Alice" + (char) 1 + "Bob", null);
        check(fallback.names().get(ALICE).equals("Alice") && fallback.names().get(BOB).equals("Bob"),
                "aligned displayname fallback is accepted");
        GroupRenameSnapshot unsafe = GroupRenameSnapshot.parse(ALICE + ";" + BOB, "Alice, Bob", null);
        check(unsafe.names().isEmpty(), "unaligned displayname does not fabricate a complete snapshot");
        rejects(() -> GroupRenameSnapshot.parse(ALICE, "", new byte[GroupRenameSnapshot.MAX_INPUT + 1]),
                "oversized native snapshot refused");
        System.out.println("PASS group rename member/roomdata parser, displayname fallback and unsafe alignment refusal");
    }

    private static void monitorTransitions() {
        GroupRenameMonitor monitor = new GroupRenameMonitor();
        Set<String> members = new LinkedHashSet<>(List.of(ALICE, BOB));
        Map<String, String> oldNames = Map.of(ALICE, "Alice", BOB, "Bob");
        Map<String, String> renamed = Map.of(ALICE, "Alice New", BOB, "Bob");
        monitor.preload(ROOM, members, oldNames);
        check(monitor.change(ROOM, members, oldNames, false, false, 1000).isEmpty(), "unrelated writes do not trigger");
        var changed = monitor.change(ROOM, members, renamed, false, true, 1001);
        check(changed.size() == 1 && changed.get(0).memberId().equals(ALICE)
                && changed.get(0).oldName().equals("Alice") && changed.get(0).newName().equals("Alice New"),
                "roomdata-only rename compares the prior nickname snapshot");
        check(monitor.admitInsert(ROOM, changed.get(0), 1001), "first system-message insert admitted");
        check(!monitor.admitInsert(ROOM, changed.get(0), 1002), "duplicate system-message insert suppressed");
        check(monitor.admitInsert(ROOM, changed.get(0), 6001), "source dedup window expires at five seconds");
        monitor.close();
        check(monitor.weight() == 0 && monitor.roomCount() == 0 && !monitor.admitInsert(ROOM, changed.get(0), 7000),
                "close releases bounded snapshots and dedup state");

        GroupRenameMonitor warming = new GroupRenameMonitor();
        check(warming.change(ROOM, members, oldNames, true, true, 1000).isEmpty(), "unknown-room baseline is not reported as a rename");
        check(warming.change(ROOM, members, renamed, false, true, 16000).isEmpty(), "15-second warmup suppresses initialization changes");
        check(warming.change(ROOM, members, oldNames, false, true, 16001).size() == 1,
                "normal room changes are detected after the warmup interval");
        warming.close();

        GroupRenameMonitor bulk = new GroupRenameMonitor();
        Set<String> before = Set.of(ALICE);
        Map<String, String> beforeNames = Map.of(ALICE, "Alice");
        bulk.preload(ROOM, before, beforeNames);
        LinkedHashSet<String> many = new LinkedHashSet<>(before);
        LinkedHashMap<String, String> manyNames = new LinkedHashMap<>(beforeNames);
        for (int index = 0; index < GroupRenameMonitor.BULK_THRESHOLD; index++) {
            String id = "wxid_joined_" + index;
            many.add(id); manyNames.put(id, "Member " + index);
        }
        check(bulk.change(ROOM, many, manyNames, true, true, 10).isEmpty(), "ten-or-more joined members trigger bulk suppression");
        check(bulk.change(ROOM, many, Map.of(ALICE, "Alice Changed", "wxid_joined_0", "Changed"), false, true, 20).isEmpty(),
                "warmup and incomplete nick maps do not emit false rename notifications");
        bulk.close();
        System.out.println("PASS group rename baseline, roomdata changes, 15s warmup, bulk suppression, five-second dedup and cleanup");
    }

    private static void capacityAndBatchEdges() {
        GroupRenameMonitor monitor = new GroupRenameMonitor();
        for (int i = 0; i < GroupRenameConfig.MAX_GROUPS; i++)
            monitor.preload("r" + i + "@chatroom", Set.of(ALICE), Map.of(ALICE, "Alice"));
        long weight = monitor.weight();
        try { monitor.preload("extra@chatroom", Set.of(ALICE), Map.of(ALICE, "Alice")); throw new AssertionError("room overflow accepted"); }
        catch (java.util.concurrent.RejectedExecutionException expected) { }
        check(monitor.weight() == weight && monitor.roomCount() == GroupRenameConfig.MAX_GROUPS, "room rejection preserves live state");
        monitor.close();
        GroupRenameMonitor bytes = new GroupRenameMonitor();
        Map<String, String> large = new LinkedHashMap<>();
        for (int i = 0; i < 63; i++) large.put("m" + i, "n".repeat(4096));
        boolean full = false;
        for (int i = 0; i < GroupRenameConfig.MAX_GROUPS; i++) {
            long previousWeight = bytes.weight(); int previousCount = bytes.roomCount();
            try { bytes.preload("b" + i + "@chatroom", large.keySet(), large); }
            catch (java.util.concurrent.RejectedExecutionException expected) {
                check(bytes.weight() == previousWeight && bytes.roomCount() == previousCount, "byte refusal is atomic"); full = true; break;
            }
        }
        check(full && bytes.weight() <= GroupRenameMonitor.SNAPSHOT_BYTES, "snapshot state has an enforced 8MiB limit"); bytes.close();
        GroupRenameMonitor dedup = new GroupRenameMonitor();
        for (int i = 0; i < GroupRenameMonitor.MAX_RECENT; i++)
            check(dedup.admitInsert(ROOM, new GroupRenameMonitor.Rename("m" + i, "A", "B"), 1000), "dedup slot admitted");
        try { dedup.admitInsert(ROOM, new GroupRenameMonitor.Rename("overflow", "A", "B"), 1000); throw new AssertionError("dedup overflow accepted"); }
        catch (java.util.concurrent.RejectedExecutionException expected) { }
        check(dedup.admitInsert(ROOM, new GroupRenameMonitor.Rename("new", "A", "B"), 6001), "expired entries are reclaimed"); dedup.close();
        GroupRenameMonitor batch = new GroupRenameMonitor();
        Map<String, String> before = new LinkedHashMap<>(), after = new LinkedHashMap<>();
        for (int i = 0; i < 10; i++) { before.put("u" + i, "old"); after.put("u" + i, "new"); }
        batch.preload(ROOM, before.keySet(), before);
        check(batch.change(ROOM, before.keySet(), after, false, true, 1).isEmpty(), "exactly ten simultaneous renames are suppressed");
        before.put("u9", "new");
        check(batch.change(ROOM, before.keySet(), before, false, true, 2).size() == 9, "nine renames are not suppressed"); batch.close();
        System.out.println("PASS exact room/byte/dedup limits, unchanged state on refusal, expiration and 9/10 rename threshold");
    }
    private static byte[] member(String id, String nickname) {
        byte[] entry = concat(field(10, id), field(18, nickname));
        return concat(varint(10), varint(entry.length), entry);
    }
    private static byte[] field(int tag, String value) {
        byte[] data = value.getBytes(StandardCharsets.UTF_8);
        return concat(varint(tag), varint(data.length), data);
    }
    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        for (byte[] part : parts) output.writeBytes(part);
        return output.toByteArray();
    }
    private static byte[] varint(int value) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        while ((value & ~0x7f) != 0) { output.write((value & 0x7f) | 0x80); value >>>= 7; }
        output.write(value);
        return output.toByteArray();
    }

    public static void main(String[] args) throws Exception {
        settingsAndBackup();
        configCodec();
        precedenceAndActivation();
        snapshotDecode();
        monitorTransitions();
        capacityAndBatchEdges();
        long envelope = (8L + 4 + 4 + 5 + 4 + 3 + 8 + 1 + 3) * 1024 * 1024;
        check(envelope == GroupRenameMonitorSettings.STATE_BYTES, "state plus capture, config/provider decode and serial scratch are included");
        check(GroupRenameMonitor.SNAPSHOT_BYTES <= GroupRenameMonitorSettings.STATE_BYTES,
                "snapshot bound is included within the declared state envelope");
    }
}
