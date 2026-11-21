package com.nice.mm.core.membertitle;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.config.SettingKey;
import com.nice.mm.core.feature.MemberTitleSettings;
import com.nice.mm.core.membertitle.MemberTitleModel.Badge;
import com.nice.mm.core.membertitle.MemberTitleModel.ColorSpec;
import com.nice.mm.core.membertitle.MemberTitleModel.Role;
import com.nice.mm.core.membertitle.MemberTitleModel.Snapshot;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class MemberTitleCoreChecks {
    private static final String ROOM_A = "1234@chatroom";
    private static final String ROOM_B = "5678@im.chatroom";
    private static final String ALICE = "wxid_alice";
    private static final String BOB = "1234@openim";
    private static final String TITLE = "组长🖍";
    private static final String COLORS = "#80112233,#00223344";

    public static void main(String[] args) throws Exception {
        checkSchemaAndDefaults();
        checkInputNormalization();
        checkBadgeSelection();
        checkEntries();
        checkCapacity();
        checkBackup();
        System.out.println("PASS member-title core defaults, rules, Unicode, ARGB, bounded codec and config backup");
    }

    private static void checkSchemaAndDefaults() {
        Map<String, Object> expected = Map.ofEntries(
                Map.entry("enable", false), Map.entry("show_member", true),
                Map.entry("owner_title", "群主"), Map.entry("admin_title", "管理员"),
                Map.entry("member_title", "群员"), Map.entry("owner_color", "#F59E0B"),
                Map.entry("admin_color", "#22C55E"), Map.entry("member_color", "#64748B"),
                Map.entry("custom_color", "#2563EB"), Map.entry("owner_text_color", "#FFFFFF"),
                Map.entry("admin_text_color", "#FFFFFF"), Map.entry("member_text_color", "#FFFFFF"),
                Map.entry("custom_text_color", "#FFFFFF"), Map.entry("custom_entries", ""));
        require(MemberTitleSettings.ID.equals("member_title"), "feature id");
        require(MemberTitleSettings.ROUTE.equals("member_title"), "feature route");
        require(MemberTitleSettings.TITLE.equals("群员头衔"), "feature title");
        Map<String, Object> actual = new HashMap<>();
        for (SettingKey<?> key : MemberTitleSettings.ALL_SETTINGS) {
            require(key.featureId().equals(MemberTitleSettings.ID), "feature setting owner " + key.id());
            require(key.id().startsWith(MemberTitleSettings.ID + "."), "qualified key " + key.id());
            require(key.backupPolicy() == BackupPolicy.INCLUDE, "backup policy " + key.id());
            require(key.accepts(key.defaultValue()), "default accepted for " + key.id());
            String suffix = key.id().substring(MemberTitleSettings.ID.length() + 1);
            require(actual.put(suffix, key.defaultValue()) == null, "unique setting " + key.id());
        }
        require(actual.equals(expected), "all 14 source defaults");
        Snapshot defaults = MemberTitleModel.read(Map.of());
        require(!defaults.enabled() && defaults.showMember() && defaults.customEntries().size() == 0,
                "default snapshot");
        require(defaults.badge(ROOM_A, ALICE, Role.OWNER) == null, "default disabled");
        reject(() -> MemberTitleModel.read(Map.of(MemberTitleSettings.SHOW_MEMBER.id(), "true")));
    }

    private static void checkInputNormalization() {
        require(MemberTitleModel.cleanTitle("\t群\r\n名  \u3000").equals("群  名"), "source title whitespace");
        require(MemberTitleModel.cleanTitle("123456😀x").equals("123456😀"), "complete supplementary character");
        require(MemberTitleModel.cleanTitle("1234567😀x").equals("1234567"), "do not cut surrogate pair");
        require(MemberTitleModel.cleanTitle("a\uD800b\uDC00c").equals("abc"), "remove malformed surrogate input");
        require(MemberTitleModel.cleanTitle("abc         def").equals("abc"), "canonical after truncation");
        require(!MemberTitleSettings.OWNER_TITLE.accepts("1234567\uD800"), "reject malformed persisted title");
        require(!MemberTitleSettings.OWNER_TITLE.accepts(" title "), "reject noncanonical persisted title");
        require(!MemberTitleSettings.OWNER_TITLE.accepts(""), "global title requires a default or name");
        require(MemberTitleSettings.OWNER_TITLE.accepts("123456😀"), "accept exact title bound");
        require(MemberTitleModel.cleanColorSpec("bad, 80112233- #00223344， #ffffff").equals(COLORS),
                "source color separators and first two valid endpoints");
        require(!MemberTitleSettings.OWNER_COLOR.accepts("junk,#112233"), "reject bad persisted endpoint");
        require(!MemberTitleSettings.OWNER_COLOR.accepts(" #112233 "), "reject noncanonical persisted color");
        require(MemberTitleSettings.OWNER_COLOR.accepts(COLORS), "accept two ARGB endpoints");
        ColorSpec gradient = MemberTitleModel.parseColorSpec(COLORS);
        require(gradient != null && gradient.isGradient() && gradient.startColor() == 0x80112233
                && gradient.endColor() == 0x00223344, "gradient alpha values");
        require(gradient.toConfigString().equals(COLORS), "gradient ARGB formatting round trip");
        require(MemberTitleModel.parseColorSpec("#00223344").toConfigString().equals("#00223344"), "solid ARGB");
        require(!MemberTitleModel.parseColorSpec("#FF112233,#112233").isGradient(), "equal endpoints are solid");
        require(MemberTitleModel.parseColorSpec("#1100GG") == null, "invalid color input");
        require(MemberTitleModel.isRoomId(ROOM_A) && MemberTitleModel.isRoomId(ROOM_B), "both room types");
        require(!MemberTitleModel.isRoomId("@chatroom") && !MemberTitleModel.isRoomId("bad\nroom@chatroom"),
                "room names must identify a record");
        require(MemberTitleModel.isMemberId(ALICE) && MemberTitleModel.isMemberId(BOB), "ordinary and OpenIM ids");
        for (String id : new String[] {ROOM_A, ROOM_B, "https://a", "ab c", "a:b", "ced81d3c1928ed934573aa30",
                "123456789012345", "@openim", "a@b@openim"}) {
            require(!MemberTitleModel.isMemberId(id), "reject non-member id " + id);
        }
    }

    private static void checkBadgeSelection() {
        MemberTitleEntries entries = MemberTitleEntries.empty()
                .with(ROOM_A, ALICE, TITLE, "", "#7055AA88")
                .with(ROOM_B, ALICE, "", COLORS, "")
                .with(ROOM_A, BOB, "", "", "#00110000");
        Snapshot snapshot = MemberTitleModel.read(Map.of(MemberTitleSettings.ENABLED.id(), true,
                MemberTitleSettings.CUSTOM_ENTRIES.id(), entries.encode()));
        Badge custom = snapshot.badge(ROOM_A, ALICE, Role.OWNER);
        require(custom.title().equals(TITLE) && custom.background().startColor() == 0xFF2563EB
                && custom.foreground().startColor() == 0x7055AA88, "custom title and independent color fallback");
        Badge role = snapshot.badge(ROOM_B, ALICE, Role.ADMIN);
        require(role.title().equals("管理员") && role.background().toConfigString().equals(COLORS)
                && role.foreground().startColor() == 0xFFFFFFFF, "standalone background override on role title");
        Badge text = snapshot.badge(ROOM_A, BOB, Role.OWNER);
        require(text.title().equals("群主") && text.background().startColor() == 0xFFF59E0B
                && text.foreground().startColor() == 0x00110000, "standalone foreground override on role title");
        Badge ordinary = snapshot.badge(ROOM_B, BOB, null);
        require(ordinary.title().equals("群员") && ordinary.background().startColor() == 0xFF64748B,
                "missing role fallback");
        require(snapshot.badge("not_a_room", ALICE, Role.OWNER) == null, "nonroom badge excluded");
        require(snapshot.badge(ROOM_B, ROOM_A, Role.OWNER) == null, "invalid sender badge excluded");
        Snapshot hidden = MemberTitleModel.read(Map.of(MemberTitleSettings.ENABLED.id(), true,
                MemberTitleSettings.SHOW_MEMBER.id(), false, MemberTitleSettings.CUSTOM_ENTRIES.id(), entries.encode()));
        require(hidden.badge(ROOM_B, BOB, Role.MEMBER) == null, "ordinary hidden");
        require(hidden.badge(ROOM_B, ALICE, Role.MEMBER) == null, "color-only ordinary override remains hidden");
        require(hidden.badge(ROOM_A, ALICE, Role.MEMBER) != null, "custom text still visible");
        require(hidden.badge(ROOM_A, BOB, Role.OWNER) != null && hidden.badge(ROOM_B, BOB, Role.ADMIN) != null,
                "privileged roles still visible");
    }

    private static void checkEntries() {
        MemberTitleEntries empty = MemberTitleEntries.empty();
        MemberTitleEntries first = empty.with(" " + ROOM_B, BOB + "\t", " \n" + TITLE + " ", COLORS, "");
        MemberTitleEntries both = first.with(ROOM_A, ALICE, "", "", "0030ee80");
        String encoded = both.encode();
        require(empty.size() == 0 && first.size() == 1 && both.size() == 2, "immutable updates");
        require(encoded.equals("v1\n" + record(ROOM_A, ALICE, "", "", "#0030EE80")
                + record(ROOM_B, BOB, TITLE, COLORS, "")), "stable canonical encoding with full ARGB");
        require(MemberTitleEntries.decode(encoded).encode().equals(encoded), "canonical byte-for-byte round trip");
        require(MemberTitleEntries.decode(encoded).get(ROOM_B, BOB).equals(first.get(ROOM_B, BOB)),
                "complete identity and stored draft values");
        require(both.get(ROOM_A, BOB) == null && both.get(ROOM_B, ALICE) == null, "no cross-group title reuse");
        require(both.without(ROOM_A, ALICE).encode().equals(first.encode()), "reset only selected target");
        require(both.with(ROOM_A, ALICE, "", "", "").encode().equals(first.encode()), "inherit all fields");
        require(first.without(ROOM_B, BOB).encode().isEmpty(), "empty table uses default encoding");
        require(first.with(ROOM_B, BOB, TITLE, COLORS, "") == first, "same entry avoids table copy");
        reject(() -> both.with("not_group", ALICE, TITLE, COLORS, ""));
        reject(() -> both.with(ROOM_A, ROOM_B, TITLE, COLORS, ""));

        String valid = record(ROOM_A, ALICE, TITLE, COLORS, "");
        for (String invalid : new String[] {null, "v1\n", "v2\n" + valid, "v1\n" + valid + valid,
                "v1\n" + valid + "unparseable", "v1\n" + valid.trim(),
                "v1\n" + record(ROOM_B, BOB, TITLE, "", "") + valid,
                "v1\n" + record(" " + ROOM_A, ALICE, TITLE, "", ""),
                "v1\n" + record(ROOM_A, "bad@chatroom", TITLE, "", ""),
                "v1\n" + record(ROOM_A, ALICE, "12345678\uD800", "", ""),
                "v1\n" + record(ROOM_A, ALICE, "\uD800", "", ""),
                "v1\n" + record(ROOM_A, ALICE, "a\rb", "", ""),
                "v1\n" + record(ROOM_A, ALICE, "a\tb", "", ""),
                "v1\n" + record(ROOM_A, ALICE, "", "", ""),
                "v1\n" + record(ROOM_A, ALICE, TITLE, "#80112233,junk", ""),
                "v1\n" + record(ROOM_A, ALICE, TITLE, "", "#aa33ff")}) {
            reject(() -> MemberTitleEntries.decode(invalid));
            require(!MemberTitleSettings.CUSTOM_ENTRIES.accepts(invalid), "schema must reject malformed override table");
        }
    }

    private static void checkCapacity() {
        StringBuilder input = new StringBuilder("v1\n");
        for (int i = 0; i < MemberTitleEntries.MAX_ENTRIES; i++) {
            input.append(record(ROOM_A, String.format(Locale.ROOT, "wxid_%04d", i), "名", "", ""));
        }
        MemberTitleEntries full = MemberTitleEntries.decode(input.toString());
        require(full.size() == MemberTitleEntries.MAX_ENTRIES, "exact record limit accepted");
        reject(() -> full.with(ROOM_B, BOB, TITLE, "", ""));
        reject(() -> MemberTitleEntries.decode(input + record(ROOM_B, BOB, TITLE, "", "")));
        require(full.with(ROOM_A, "wxid_0000", "另一个", "", "").size() == full.size(),
                "existing entry can be updated at record limit");

        String longestRoom = "a".repeat(119) + "@chatroom";
        StringBuilder longest = new StringBuilder("v1\n");
        int count = 0;
        while (true) {
            String line = record(longestRoom, String.format(Locale.ROOT, "wxid_%04d", count) + "z".repeat(71),
                    "长".repeat(8), COLORS, COLORS);
            if (longest.length() + line.length() > MemberTitleEntries.MAX_ENCODED_CHARS) break;
            longest.append(line);
            count++;
        }
        MemberTitleEntries nearLimit = MemberTitleEntries.decode(longest.toString());
        require(nearLimit.size() == count && count < MemberTitleEntries.MAX_ENTRIES, "independent character limit");
        String largestNext = String.format(Locale.ROOT, "wxid_%04d", count) + "z".repeat(71);
        reject(() -> nearLimit.with(longestRoom, largestNext, "长".repeat(8), COLORS, COLORS));
        reject(() -> MemberTitleEntries.decode(longest + record(longestRoom, largestNext, "长".repeat(8), COLORS, COLORS)));
    }

    private static void checkBackup() throws Exception {
        // Exercise the actual unified schema and codec independently of the feature registry install.
        ConfigSchema schema = new ConfigSchema(MemberTitleSettings.ALL_SETTINGS);
        Map<String, Object> settings = new HashMap<>(schema.defaults());
        settings.put(MemberTitleSettings.ENABLED.id(), true);
        settings.put(MemberTitleSettings.SHOW_MEMBER.id(), false);
        settings.put(MemberTitleSettings.ADMIN_TITLE.id(), "办事员😀");
        settings.put(MemberTitleSettings.ADMIN_TEXT_COLOR.id(), COLORS);
        settings.put(MemberTitleSettings.CUSTOM_ENTRIES.id(), MemberTitleEntries.empty()
                .with(ROOM_A, ALICE, TITLE, COLORS, "#00AABBCC")
                .with(ROOM_B, BOB, "", "", "#80FFEE33").encode());
        byte[] exported = ConfigCodec.encode(schema, settings, true);
        require(ConfigCodec.decode(schema, exported, true).equals(settings), "all settings round trip via actual backup");

        String invalid = "v1\n" + record(ROOM_A, ALICE, TITLE, COLORS, "")
                + record(ROOM_B, BOB, TITLE, "#12345", "");
        Map<String, Object> corruptSettings = new HashMap<>(settings);
        corruptSettings.put(MemberTitleSettings.CUSTOM_ENTRIES.id(), invalid);
        reject(() -> ConfigCodec.encode(schema, corruptSettings, true));
        try {
            ConfigCodec.decode(schema, backupWithRawOverrides(invalid), true);
            throw new AssertionError("corrupt backup imported");
        } catch (IOException expected) {
            require(expected.getCause() instanceof IllegalArgumentException, "backup failed schema validation");
        }
    }

    private static byte[] backupWithRawOverrides(String raw) throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(buffer)) {
            out.writeInt(0x4E494345);
            out.writeInt(2);
            out.writeBoolean(true);
            out.writeInt(1);
            out.writeUTF(MemberTitleSettings.CUSTOM_ENTRIES.id());
            out.writeByte(3);
            byte[] encoded = raw.getBytes(StandardCharsets.UTF_8);
            out.writeInt(encoded.length);
            out.write(encoded);
        }
        buffer.write(MessageDigest.getInstance("SHA-256").digest(buffer.toByteArray()));
        return buffer.toByteArray();
    }

    private static String record(String room, String member, String title, String color, String foreground) {
        return room + "\t" + member + "\t" + title + "\t" + color + "\t" + foreground + "\n";
    }

    private static void require(boolean condition, String invariant) {
        if (!condition) throw new AssertionError(invariant);
    }

    private static void reject(ThrowingAction action) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        } catch (Exception unexpected) {
            throw new AssertionError("unexpected failure", unexpected);
        }
        throw new AssertionError("accepted invalid input");
    }

    @FunctionalInterface
    private interface ThrowingAction { void run() throws Exception; }

    private MemberTitleCoreChecks() { }
}
