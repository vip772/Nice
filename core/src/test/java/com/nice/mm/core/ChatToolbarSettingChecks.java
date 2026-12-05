package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.config.SettingKey;
import com.nice.mm.core.feature.ChatToolbarSettings;
import com.nice.mm.core.feature.ChatToolbarSettings.Item;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Source normalization, strict import validation and real Nice codec boundaries without Android. */
public final class ChatToolbarSettingChecks {
    private static int assertions;
    private ChatToolbarSettingChecks() { }
    private static void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
    @FunctionalInterface private interface Action { void run() throws Exception; }
    private static void reject(Action action, String message) throws Exception {
        try { action.run(); }
        catch (IllegalArgumentException expected) { assertions++; return; }
        throw new AssertionError(message);
    }
    private static void rejectCodec(Action action, String message) throws Exception {
        try { action.run(); }
        catch (IOException expected) { assertions++; return; }
        throw new AssertionError(message);
    }
    private static void catalog() {
        var expected = List.of("quick_reply", "album", "system_camera", "camera", "video_call", "voice_call",
                "location", "red_packet", "gift", "transfer", "voice_input", "favorite", "solitaire",
                "contact_card", "file", "music");
        check(ChatToolbarSettings.tools().stream().map(ChatToolbarSettings.Tool::id).toList().equals(expected),
                "All sixteen source tools keep their order and IDs");
        check(ChatToolbarSettings.defaultItems().stream().map(Item::id).toList().equals(expected), "Complete source defaults");
        for (var tool : ChatToolbarSettings.tools()) {
            check(ChatToolbarSettings.tool(tool.id()) == tool, "ID resolves the exact immutable tool");
            check(ChatToolbarSettings.defaultItems().stream().filter(item -> item.id().equals(tool.id()))
                    .allMatch(item -> item.enabled() != item.id().equals(ChatToolbarSettings.QUICK_REPLY_ID)),
                    "Only quick reply defaults off");
            for (String resource : tool.resourceNames())
                check(ChatToolbarSettings.toolForResourceName(resource) == tool, "All original resource aliases resolve");
            for (String title : tool.hostTitles())
                check(ChatToolbarSettings.toolForHostTitle("\u00a0" + title + "\u3000") == tool, "Kotlin-trimmed title resolves");
        }
        check(ChatToolbarSettings.toolForResourceName("panel_icon_voipvoice").id().equals("voice_call")
                && ChatToolbarSettings.toolForHostTitle("多人通话").id().equals("voice_call"), "Both native voice aliases remain");
        check(ChatToolbarSettings.tool(null) == null && ChatToolbarSettings.tool("unknown") == null
                && ChatToolbarSettings.toolForResourceName(null) == null && ChatToolbarSettings.toolForHostTitle(null) == null,
                "Unknown native tools are not advertised");
        check(new HashSet<>(expected).size() == 16, "Tool identities unique");
    }
    private static void normalization() throws Exception {
        check(ChatToolbarSettings.loadItems("[]").equals(ChatToolbarSettings.defaultItems()), "Empty saved selection appends defaults");
        check(ChatToolbarSettings.parseItems(" \n\t").equals(ChatToolbarSettings.defaultItems()), "Blank source input defaults");
        check(ChatToolbarSettings.parseItems("\u00a0\u3000").equals(ChatToolbarSettings.defaultItems())
                && ChatToolbarSettings.parseQuickReplies("\u00a0\u3000").isEmpty(), "Kotlin isBlank source input defaults");
        String items = "[{\"id\":\"\u00a0music\u3000\",\"enabled\":false},{\"id\":\"music\",\"enabled\":true},"
                + "{\"id\":\"quick_reply\"},{\"id\":\"unknown\",\"enabled\":false}]";
        var parsed = ChatToolbarSettings.loadItems(items);
        check(parsed.size() == 16 && parsed.get(0).equals(new Item("music", false)), "Order and first duplicate retained");
        check(parsed.get(1).equals(new Item("quick_reply", true)), "Missing enabled uses the source true fallback");
        check(parsed.get(2).equals(new Item("album", true)), "Missing known tools append in source order");
        check(ChatToolbarSettings.parseItems(ChatToolbarSettings.saveItems(parsed)).equals(parsed), "Normalized items round trip");
        var saved = ChatToolbarSettings.loadItems(ChatToolbarSettings.encodeItems(List.of(
                new Item("unknown", true), new Item("camera", false), new Item("camera", true))));
        check(saved.size() == 16 && saved.get(0).equals(new Item("camera", false)), "Writer filters unknown and first duplicate wins");
        check(saved.stream().filter(item -> item.id().equals("quick_reply")).noneMatch(Item::enabled),
                "Writer supplements disabled quick reply when absent");
        check(ChatToolbarSettings.loadQuickReplies("[\" a \",\"\u3000\",\"a\",\" b \"]").equals(List.of("a", "a", "b")),
                "Source load trims, removes blanks and retains duplicates");
        String replies = ChatToolbarSettings.saveQuickReplies(List.of(" a ", "\u00a0", "a", "\u3000b\u2007", "b"));
        check(replies.equals("[\"a\",\"b\"]"), "Source save deduplicates in first occurrence order");
        check(ChatToolbarSettings.loadQuickReplies("").isEmpty(), "Missing source replies are empty");
        String text = "中文😀 \"quoted\" \\ slash / line\nnext\tend\b\f\r\u0001!";
        check(ChatToolbarSettings.parseQuickReplies(ChatToolbarSettings.encodeQuickReplies(List.of(text))).equals(List.of(text)),
                "Escapes, controls, Chinese and supplementary characters round trip");
        check(ChatToolbarSettings.parseQuickReplies("[\"\\u4e2d\\u6587\\ud83d\\ude00\\/\"]").equals(List.of("中文😀/")),
                "Standard escaped UTF-16 pairs decode correctly");
        for (String malformed : List.of("{}", "[", "[1]", "[true]", "[null]", "[[\"x\"]]", "[\"x\",]",
                "[\"x\"] tail", "[\"\\x\"]", "[\"\\uZZZZ\"]", "[\"\\ud800\"]", "[\"\\udc00\"]", "[\"line\nnext\"]")) {
            check(!ChatToolbarSettings.QUICK_REPLIES.accepts(malformed), "Malformed replies rejected before persistence");
            reject(() -> ChatToolbarSettings.parseQuickReplies(malformed), "Malformed replies must not silently reset");
        }
        for (String malformed : List.of("{}", "[null]", "[[]]", "[{\"id\":true}]", "[{\"id\":\"album\",\"enabled\":\"false\"}]",
                "[{\"id\":\"album\",\"id\":\"camera\"}]", "[{\"id\":\"album\",\"extra\":true}]", "[{},]", "[]x")) {
            check(!ChatToolbarSettings.ITEMS.accepts(malformed), "Malformed item shape rejected before persistence");
            reject(() -> ChatToolbarSettings.parseItems(malformed), "Malformed items must not silently reset");
        }
        reject(() -> ChatToolbarSettings.encodeQuickReplies(List.of("\ud800")), "Encoder refuses malformed UTF-16");
    }
    private static String byteBoundaryReplies() {
        List<String> replies = new ArrayList<>();
        for (int index = 0; index < 16; index++) {
            String prefix = index + ":";
            int length = index == 15 ? 32764 : 32765;
            replies.add(prefix + "x".repeat(length - prefix.length()));
        }
        return ChatToolbarSettings.encodeQuickReplies(replies);
    }
    private static void capacity() throws Exception {
        String itemBoundary = "[]" + " ".repeat(ChatToolbarSettings.MAX_ITEMS_JSON_BYTES - 2);
        check(ChatToolbarSettings.ITEMS.accepts(itemBoundary), "Items exactly at UTF-8 limit accepted");
        check(!ChatToolbarSettings.ITEMS.accepts(itemBoundary + " "), "Items one byte over refused");
        String replyBoundary = byteBoundaryReplies();
        check(replyBoundary.getBytes(StandardCharsets.UTF_8).length == ChatToolbarSettings.MAX_QUICK_REPLIES_JSON_BYTES,
                "Fixture reaches exact 512 KiB boundary");
        check(ChatToolbarSettings.QUICK_REPLIES.accepts(replyBoundary), "Replies at byte boundary accepted");
        check(!ChatToolbarSettings.QUICK_REPLIES.accepts(replyBoundary + " "), "Replies one byte over refused");
        var oversized = new ArrayList<>(ChatToolbarSettings.parseQuickReplies(replyBoundary));
        oversized.set(15, oversized.get(15) + "x");
        reject(() -> ChatToolbarSettings.encodeQuickReplies(oversized), "Encoding cannot exceed limit or truncate");
        var unicode = new ArrayList<String>();
        for (int index = 0; index < 6; index++) unicode.add(index + "中".repeat(30000));
        reject(() -> ChatToolbarSettings.encodeQuickReplies(unicode), "UTF-8 byte limit applies even below char limit");
        check(ChatToolbarSettings.loadQuickReplies(ChatToolbarSettings.saveQuickReplies(List.of("x".repeat(32768))))
                .get(0).length() == 32768, "Native text limit remains available without an 8192-char reduction");
        reject(() -> ChatToolbarSettings.saveQuickReplies(List.of("x".repeat(32769))), "One char beyond sender limit refused");
        List<String> count = new ArrayList<>();
        for (int index = 0; index < ChatToolbarSettings.MAX_QUICK_REPLIES; index++) count.add("reply " + index);
        check(ChatToolbarSettings.loadQuickReplies(ChatToolbarSettings.saveQuickReplies(count)).equals(count), "All 256 replies retained");
        count.add("one too many");
        reject(() -> ChatToolbarSettings.encodeQuickReplies(count), "Writer does not silently discard reply 257");
        String tooMany = "[\"x\"" + ",\"x\"".repeat(ChatToolbarSettings.MAX_QUICK_REPLIES) + "]";
        check(!ChatToolbarSettings.QUICK_REPLIES.accepts(tooMany), "Reader also enforces reply count");
    }
    private static void schemaAndBackup() throws Exception {
        var settings = ChatToolbarSettings.ALL_SETTINGS;
        ConfigSchema schema = new ConfigSchema(settings);
        check(settings.size() == 4 && new HashSet<>(settings).size() == 4, "Exactly four independent settings");
        check(!ChatToolbarSettings.ENABLED.defaultValue() && ChatToolbarSettings.DISPLAY_MODE.defaultValue().equals("both")
                && ChatToolbarSettings.ITEMS.defaultValue().equals("[]") && ChatToolbarSettings.QUICK_REPLIES.defaultValue().equals("[]"),
                "Source defaults preserved in Nice schema");
        for (var key : settings) {
            check(key.featureId().equals("chat_toolbar") && key.id().startsWith("chat_toolbar.")
                    && key.backupPolicy() == BackupPolicy.INCLUDE, "All portable settings are feature-owned and backed up");
            check(!key.accepts(null), "Null setting refused");
        }
        for (Object value : List.of("BOTH", "", "unknown", 1, false))
            check(!ChatToolbarSettings.DISPLAY_MODE.accepts(value), "Display mode only accepts source IDs");
        for (boolean enabled : new boolean[]{false, true}) for (String mode : List.of("both", "icon", "text")) {
            Map<String, Object> values = new HashMap<>(schema.defaults());
            values.put(ChatToolbarSettings.ENABLED.id(), enabled);
            values.put(ChatToolbarSettings.DISPLAY_MODE.id(), mode);
            values.put(ChatToolbarSettings.ITEMS.id(), ChatToolbarSettings.saveItems(List.of(new Item("file", false))));
            values.put(ChatToolbarSettings.QUICK_REPLIES.id(), ChatToolbarSettings.saveQuickReplies(List.of("你好😀", "quote \" / \\")));
            for (boolean backup : new boolean[]{false, true})
                check(ConfigCodec.decode(schema, ConfigCodec.encode(schema, values, backup), backup).equals(values),
                        "Every switch/mode and both JSON settings survive persistence and backup");
        }
        for (boolean backup : new boolean[]{false, true}) {
            byte[] older = ConfigCodec.encode(new ConfigSchema(List.of()), Map.of(), backup);
            check(ConfigCodec.decode(schema, older, backup).equals(schema.defaults()), "Old config defaults missing fields without activation");
            byte[] damaged = ConfigCodec.encode(schema, Map.of(), backup);
            damaged[damaged.length - 1] ^= 1;
            rejectCodec(() -> ConfigCodec.decode(schema, damaged, backup), "Corrupt backup refused");
            var unchecked = new SettingKey<>(ChatToolbarSettings.QUICK_REPLIES.id(), ChatToolbarSettings.ID,
                    String.class, "[null]", 1, BackupPolicy.INCLUDE, value -> true);
            byte[] malformed = ConfigCodec.encode(new ConfigSchema(List.of(unchecked)), Map.of(), backup);
            rejectCodec(() -> ConfigCodec.decode(schema, malformed, backup), "Invalid reply JSON in a valid-checksum backup refused");
        }
        String maximum = byteBoundaryReplies();
        byte[] encoded = ConfigCodec.encode(schema, Map.of(ChatToolbarSettings.QUICK_REPLIES.id(), maximum), false);
        check(encoded.length < ConfigCodec.MAX_BYTES, "Maximum toolbar content fits standalone Nice configuration");
        List<SettingKey<?>> combined = new ArrayList<>(settings);
        var other = new SettingKey<>("fixture.payload", "fixture", String.class, "", 1, BackupPolicy.INCLUDE, value -> true);
        combined.add(other);
        var combinedSchema = new ConfigSchema(combined);
        var combinedValues = Map.of(ChatToolbarSettings.QUICK_REPLIES.id(), maximum, other.id(), "x".repeat(512 * 1024));
        check(combinedSchema.validate(combinedValues).size() == 5, "Independent settings can each be valid");
        rejectCodec(() -> ConfigCodec.encode(combinedSchema, combinedValues, false), "Global 1 MiB boundary still refuses combined excess");
    }
    public static void main(String[] args) throws Exception {
        catalog(); normalization(); capacity(); schemaAndBackup();
        System.out.println("PASS ChatToolbarSettingChecks: " + assertions + " assertions; pure Java settings/JSON/backup boundaries");
    }
}
