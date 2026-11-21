package com.nice.mm.runtime.config;

import android.os.Bundle;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.MemberTitleSettings;
import com.nice.mm.core.membertitle.MemberTitleEntries;
import com.nice.mm.core.membertitle.MemberTitleModel;
import com.nice.mm.core.membertitle.MemberTitleModel.Role;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Consumer;

/** Exercises the production protocol with typed Bundle values and real backup persistence. */
public final class MemberTitleProtocolChecks {
    private static final String ROOM = "1@chatroom";
    private static final String OTHER_ROOM = "2@im.chatroom";
    private static final String ALICE = "wxid_alice";
    private static final String BOB = "wxid_bob";
    private static final String TITLE = "楼主😀";
    private static final String BACKGROUND = "#80112233,#00223344";
    private static final String FOREGROUND = "#00AA2233";
    private static final ConfigSchema SCHEMA = new ConfigSchema(
            java.util.stream.Stream.concat(MemberTitleSettings.ALL_SETTINGS.stream(),
                    java.util.stream.Stream.of(ConfigSchema.LOGGING_ENABLED)).toList());

    public static void main(String[] args) throws Exception {
        testDecode();
        testCompareAndMerge();
        testDisableAndBackup();
        System.out.println("PASS member-title Bundle fields, per-member compare-and-merge, disabled rejection, reset and backup");
    }

    private static void testDecode() {
        var decoded = MemberTitleConfigProtocol.decode(MemberTitleConfigProtocol.encode(
                ROOM, ALICE, null, "  " + TITLE + "\t", "80112233－invalid," + BACKGROUND, "00aa2233"));
        check(decoded.room().equals(ROOM) && decoded.member().equals(ALICE), "preserve request identity");
        check(decoded.title().equals(TITLE) && decoded.color().equals(BACKGROUND)
                && decoded.textColor().equals(FOREGROUND), "encode normalizes draft title and both colors");
        check(decoded.beforeTitle().isEmpty() && decoded.beforeColor().isEmpty() && decoded.beforeTextColor().isEmpty(),
                "missing override encodes as three empty compare values");
        check(MemberTitleConfigProtocol.decode(MemberTitleConfigProtocol.encode(OTHER_ROOM, "1@openim", null,
                "123456😀", BACKGROUND, FOREGROUND)).title().equals("123456😀"), "exact title limit accepted");
        var malformed = java.util.List.<Consumer<Bundle>>of(
                bundle -> bundle.remove("room"),
                bundle -> bundle.putString("extra", "unused"),
                bundle -> { bundle.remove("title"); bundle.putString("typo", "same size"); },
                bundle -> bundle.putInt("title", 12),
                bundle -> bundle.putBoolean("beforeTitle", false),
                bundle -> bundle.putString("textColor", null),
                bundle -> bundle.putString("room", "wxid_alice"),
                bundle -> bundle.putString("room", " @chatroom"),
                bundle -> bundle.putString("room", "x".repeat(180) + "@chatroom"),
                bundle -> bundle.putString("member", ROOM),
                bundle -> bundle.putString("member", "a".repeat(81)),
                bundle -> bundle.putString("member", "  " + ALICE + " "),
                bundle -> bundle.putString("title", "x".repeat(9)),
                bundle -> bundle.putString("title", "1234567\uD800"),
                bundle -> bundle.putString("beforeTitle", "\n前任"),
                bundle -> bundle.putString("beforeTitle", "x".repeat(9)),
                bundle -> bundle.putString("color", "#80112233, #00223344"),
                bundle -> bundle.putString("color", "bad,#112233"),
                bundle -> bundle.putString("textColor", "#aa2233"),
                bundle -> bundle.putString("beforeColor", "#10GGEE"),
                bundle -> bundle.putString("beforeTextColor", "#ffaa0055"),
                bundle -> bundle.putString("beforeTextColor", "#112233,#223344,#334455"));
        reject(() -> MemberTitleConfigProtocol.decode(null));
        reject(() -> MemberTitleConfigProtocol.decode(new Bundle()));
        for (int index = 0; index < malformed.size(); index++) {
            Bundle input = MemberTitleConfigProtocol.encode(ROOM, ALICE, null, TITLE, BACKGROUND, FOREGROUND);
            malformed.get(index).accept(input);
            int caseNumber = index;
            reject(() -> MemberTitleConfigProtocol.decode(input), "decode case " + caseNumber);
        }
        reject(() -> new MemberTitleConfigProtocol.Request(ROOM, ALICE, "x".repeat(9), BACKGROUND,
                FOREGROUND, "", "", ""), "direct request checks title length");
        reject(() -> new MemberTitleConfigProtocol.Request(ROOM, ALICE, TITLE, BACKGROUND + ",bad",
                FOREGROUND, "", "", ""), "direct request checks color encoding");
    }

    private static void testCompareAndMerge() {
        Map<String, Object> initial = baseline();
        MemberTitleEntries entries = entries(initial);
        var alice = request(ROOM, ALICE, entries.get(ROOM, ALICE), TITLE, BACKGROUND, FOREGROUND);
        var bob = request(ROOM, BOB, entries.get(ROOM, BOB), "新管", "", "#FFFFFF");
        var otherRoom = request(OTHER_ROOM, ALICE, entries.get(OTHER_ROOM, ALICE), "另一群", "#CC2233", "");
        Map<String, Object> afterBob = commit(initial, bob);
        Map<String, Object> concurrent = commit(afterBob, otherRoom);
        concurrent.put(MemberTitleSettings.OWNER_TITLE.id(), "新群主");
        concurrent.put(ConfigSchema.LOGGING_ENABLED.id(), true);
        Map<String, Object> merged = commit(concurrent, alice);
        check(entries(merged).get(ROOM, ALICE).title().equals(TITLE), "Alice's edit committed");
        check(entries(merged).get(ROOM, BOB).title().equals("新管"), "preserve another member's concurrent edit");
        check(entries(merged).get(OTHER_ROOM, ALICE).title().equals("另一群"), "preserve same member in another room");
        check(entries(initial).get(ROOM, ALICE).title().equals("旧头衔"), "apply leaves original map unchanged");
        unchangedExceptEntries(concurrent, merged);
        check(MemberTitleConfigProtocol.apply(merged, alice) == null, "stale edit of one member conflicts");
        var secondEdit = request(ROOM, ALICE, entries(merged).get(ROOM, ALICE), TITLE, "#00112233", FOREGROUND);
        var staleReset = request(ROOM, ALICE, entries(merged).get(ROOM, ALICE), "", "", "");
        Map<String, Object> recolored = commit(merged, secondEdit);
        check(MemberTitleConfigProtocol.apply(recolored, staleReset) == null, "color-only edit invalidates stale reset");
        var foregroundEdit = request(ROOM, ALICE, entries(recolored).get(ROOM, ALICE), TITLE, "#00112233", "#00111122");
        Map<String, Object> newForeground = commit(recolored, foregroundEdit);
        check(MemberTitleConfigProtocol.apply(newForeground, foregroundEdit) == null, "foreground conflict uses compare tuple");
        var reset = request(ROOM, ALICE, entries(newForeground).get(ROOM, ALICE), "", "", "");
        Map<String, Object> cleared = commit(newForeground, reset);
        check(entries(cleared).get(ROOM, ALICE) == null, "reset removes exactly one member override");
        check(entries(cleared).get(ROOM, BOB) != null && entries(cleared).get(OTHER_ROOM, ALICE) != null,
                "reset preserves other members and rooms");
        unchangedExceptEntries(newForeground, cleared);
    }

    private static void testDisableAndBackup() throws Exception {
        Map<String, Object> initial = baseline();
        var request = request(ROOM, ALICE, entries(initial).get(ROOM, ALICE), TITLE, BACKGROUND, FOREGROUND);
        Map<String, Object> disabled = new TreeMap<>(initial);
        disabled.put(MemberTitleSettings.ENABLED.id(), false);
        check(MemberTitleConfigProtocol.apply(disabled, request) == null && entries(disabled).size() == 2,
                "a pending write is rejected when feature has been disabled");
        var reset = request(ROOM, ALICE, entries(disabled).get(ROOM, ALICE), "", "", "");
        check(MemberTitleConfigProtocol.apply(disabled, reset) == null, "reset also rejected when disabled");
        Map<String, Object> result = commit(initial, request);
        byte[] backup = ConfigCodec.encode(SCHEMA, result, true);
        Map<String, Object> restored = ConfigCodec.decode(SCHEMA, backup, true);
        check(restored.equals(result), "actual ConfigCodec retains every member title setting");
        var badge = MemberTitleModel.read(restored).badge(ROOM, ALICE, Role.MEMBER);
        check(badge != null && badge.title().equals(TITLE) && badge.background().toConfigString().equals(BACKGROUND)
                && badge.foreground().toConfigString().equals(FOREGROUND), "restored config resolves the actual ARGB badge");
    }

    private static Map<String, Object> baseline() {
        Map<String, Object> values = new TreeMap<>(SCHEMA.defaults());
        values.put(MemberTitleSettings.ENABLED.id(), true);
        values.put(MemberTitleSettings.SHOW_MEMBER.id(), false);
        values.put(MemberTitleSettings.OWNER_TITLE.id(), "首任");
        values.put(MemberTitleSettings.CUSTOM_TEXT_COLOR.id(), "#88990000");
        values.put(MemberTitleSettings.CUSTOM_ENTRIES.id(), MemberTitleEntries.empty()
                .with(ROOM, ALICE, "旧头衔", "#112233", "").with(ROOM, BOB, "旧管", "", "").encode());
        return values;
    }

    private static MemberTitleConfigProtocol.Request request(String room, String member, MemberTitleEntries.Entry before,
            String title, String color, String textColor) {
        return MemberTitleConfigProtocol.decode(MemberTitleConfigProtocol.encode(room, member, before, title, color, textColor));
    }

    private static MemberTitleEntries entries(Map<String, Object> values) {
        return MemberTitleModel.read(values).customEntries();
    }

    private static Map<String, Object> commit(Map<String, Object> current, MemberTitleConfigProtocol.Request request) {
        Map<String, Object> next = MemberTitleConfigProtocol.apply(current, request);
        check(next != null, "expected single-member write to commit");
        return next;
    }

    private static void unchangedExceptEntries(Map<String, Object> before, Map<String, Object> after) {
        for (var key : SCHEMA.keys()) {
            if (key == MemberTitleSettings.CUSTOM_ENTRIES) continue;
            check(Objects.equals(before.get(key.id()), after.get(key.id())), "untouched global field " + key.id());
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void reject(Runnable action) { reject(action, "malformed request"); }

    private static void reject(Runnable action, String invariant) {
        try { action.run(); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("expected rejection for " + invariant);
    }

    private MemberTitleProtocolChecks() { }
}
