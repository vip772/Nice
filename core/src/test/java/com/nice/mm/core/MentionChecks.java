package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.MentionExtensionSettings;
import com.nice.mm.core.feature.MentionPolicy;
import com.nice.mm.core.lifecycle.BudgetCache;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Wire-level policy and full settings restoration; no host or user data. */
public final class MentionChecks {
    private MentionChecks() { }
    private static void check(boolean value) { if (!value) throw new AssertionError(); }

    private static void checkHiddenZeroWidth() {
        String zero = "\u200B";
        String at = "@" + zero.repeat(14);
        String body = "保留" + zero + "正文";
        int one = MentionPolicy.users(MentionPolicy.merge("", List.of("member"))).size();
        int two = MentionPolicy.users(MentionPolicy.merge("", List.of("member", "other"))).size();
        checkHidden("native separator", body, at + "\u2005" + body, one, List.of());
        checkHidden("unseparated nickname at end", body, body + at, one, List.of("联系人备注"));
        checkHidden("single U+200B before a space", body, "@" + zero + " " + body, one, List.of());
        checkHidden("bare nickname before punctuation", "，" + body, at + "，" + body, one, List.of());
        checkHidden("bare nickname before newline", "\n" + body, at + "\n" + body, one, List.of());
        checkHidden("empty body keeps placeholder", zero, at, one, List.of());
        checkHidden("two bare mentions", body, at + " " + at + " " + body, two, List.of());
        String mixed = at + " 保留 @甲\u2005" + body;
        checkHidden("bare and native together", "保留 " + body, mixed, two, List.of());
        checkHidden("keep unassigned zero-width text before native mention", at + " 保留 " + body, mixed, one, List.of());
        checkHidden("native followed by bare", "保留 " + body, "@甲\u2005保留 " + at + " " + body, two, List.of());
        checkHidden("regular contact-name fallback counts first", at + " " + body, at + " @甲 " + body, one, List.of("甲"));
        checkHidden("no recipient list", null, at + " " + body, MentionPolicy.users("").size(), List.of());
        String inline = at + " " + body + MentionPolicy.merge("", List.of("member"));
        int inlineCount = MentionPolicy.users(MentionPolicy.messageSource(inline)).size();
        check(inlineCount == one);
        checkHidden("body source does not authorize the new fallback", null, inline, inlineCount, List.of());
        checkHidden("standalone zero width is not a mention", null, zero + body, one, List.of());
        checkHidden("no boundary before visible text", null, at + body, one, List.of());
        checkHidden("too many unassigned candidates", null, at + " " + at + " " + body, one, List.of());
        checkHidden("not all recipients matched", null, at + " " + body, two, List.of());
        checkHidden("still accept native visible nickname with U+200B", body, at + "可见名\u2005" + body,
                one, List.of());
        checkHidden("typed @ before selection", "先写 @名单成员 这段要留，再选 正文",
                "先写 @名单成员 这段要留，再选 @乙\u2005正文", one, List.of("乙"));
        checkHidden("embedded at in native nickname", body, "@甲@家\u2005" + body, one, List.of());
        checkHidden("known nickname with spaced at", body, "@甲 @家\u2005" + body, one, List.of("甲 @家"));
        checkHidden("still accept repeated native mention", body, "@甲\u2005@甲\u2005" + body, one, List.of());
    }

    private static void checkHidden(String label, String expected, String text, int count, List<String> names) {
        if (!java.util.Objects.equals(expected, MentionPolicy.hidden(text, count, names))) throw new AssertionError(label);
    }

    public static void main(String[] args) throws Exception {
        checkHiddenZeroWidth();
        for (List<String> users : List.of(List.<String>of(), List.of("self"), List.of("SELF", "SELF"),
                List.of("self", "other", "other"), List.of("notify@all"),
                List.of("announcement@all", "notify@all"))) {
            for (String self : List.of("", "self", "other")) for (boolean incoming : new boolean[]{true, false}) {
                List<String> unique = users.stream().distinct().toList();
                String expected = users.contains("announcement@all") ? "" : users.contains("notify@all") ? "@所有人" :
                        unique.isEmpty() ? "" : incoming && !self.isBlank() && unique.size() == 1 && unique.get(0).equalsIgnoreCase(self)
                        ? "@我" : "@" + unique.size() + "人";
                check(MentionPolicy.avatarSummary(users).label(self, incoming).equals(expected));
            }
        }
        // Reusing restore metadata across account changes still recalculates @我.
        var summary = MentionPolicy.avatarSummary(List.of("self"));
        check(summary.label("self", true).equals("@我") && summary.label("other", true).equals("@1人"));
        check(MentionPolicy.avatarSummary(List.of("self", "other")).single().isEmpty());
        long now = 1_800_000_000_000L;
        check(MentionPolicy.messageMillis(now / 1000) == now);
        check(MentionPolicy.messageMillis(now) == now);
        check(MentionPolicy.messageMillis(-1) == 0);
        check(MentionPolicy.fresh(now / 1000, now, now));
        check(MentionPolicy.fresh(now - 9_000, now, now));
        check(!MentionPolicy.fresh(now - 11_000, now, now));
        check(!MentionPolicy.fresh(now - 301_000, now - 400_000, now));
        check(!MentionPolicy.fresh(now + 301_000, now, now));
        check(MentionPolicy.body("#aab hello", "#aa") == null);
        check(MentionPolicy.body("prefix #aa hello", "#aa") == null);
        check(MentionPolicy.body("#aa", "#aa").equals("\u200B"));
        check(MentionPolicy.body("#aa  正文", "#aa").equals("正文"));
        check(!MentionExtensionSettings.validCommand("#a a"));
        check(!MentionExtensionSettings.validCommand("#aa\u200B"));
        check(!MentionExtensionSettings.validCommand("x".repeat(65)));
        List<String> members = new ArrayList<>(List.of("self", "weixin", "filehelper", "notify@all", "member", "member"));
        for (int i = 0; i < 600; i++) members.add("wxid_" + i);
        List<String> selected = MentionPolicy.recipients(members, "self");
        check(selected.size() == 499 && selected.get(0).equals("member") && !selected.contains("self"));
        check(MentionPolicy.recipients(members, "").isEmpty());
        String source = MentionPolicy.merge("<msgsource><other>kept</other></msgsource>", List.of("a", "b", "a"));
        check(source.contains("<other>kept</other>") && MentionPolicy.users(source).equals(List.of("a", "b", "a")));
        check(MentionPolicy.users(MentionPolicy.merge(source, List.of("c"))).equals(List.of("c")));
        check(MentionPolicy.hidden("@甲\u2005你好 @乙\u2005", 2, List.of()).equals("你好 "));
        check(MentionPolicy.hidden("hello a@example.com", 1, List.of("example.com")) == null);
        check(MentionPolicy.hidden("@甲\u2005", 1, List.of()).equals("\u200B"));
        check(MentionPolicy.hidden("@甲\u2005", 2, List.of()) == null);
        check(MentionPolicy.xml("<正文>&", source).contains("&lt;正文&gt;&amp;"));
        check(MentionPolicy.label(List.of("self"), "self", true).equals("@我"));
        check(MentionPolicy.label(List.of("self"), "self", false).equals("@1人"));
        check(MentionPolicy.label(List.of("a", "a", "b"), "self", true).equals("@2人"));
        check(MentionPolicy.label(List.of("notify@all"), "self", true).equals("@所有人"));
        check(MentionPolicy.label(List.of("announcement@all"), "self", true).isEmpty());
        check(MentionPolicy.noticeKind("<msgsource><atuserlist>self</atuserlist></msgsource>", "正文", "self") == 1);
        check(MentionPolicy.noticeKind("<msgsource><atall>1</atall></msgsource>", "正文", "self") == 2);
        check(MentionPolicy.noticeKind("<msgsource><atuserlist>announcement@all,self</atuserlist></msgsource>", "正文", "self") == 0);
        check(MentionPolicy.noticeKind("<msgsource><atuserlist>other</atuserlist></msgsource>", "@self\u2005", "self") == 0);
        check(MentionPolicy.noticeKind("<msgsource><atuserlist>self</atuserlist></msgsource>", "@所有人\u2005", "self") == 2);
        check(MentionPolicy.users("&lt;msgsource&gt;&lt;atuserlist&gt;self;other&lt;/atuserlist&gt;&lt;/msgsource&gt;").equals(List.of("self", "other")));
        check(MentionPolicy.messageSource("<refermsg><msgsource><atuserlist>self</atuserlist></msgsource></refermsg>").isEmpty());
        ConfigSchema schema = ConfigSchema.standard();
        Map<String, Object> configured = new HashMap<>(schema.defaults());
        for (var key : MentionExtensionSettings.ALL_SETTINGS) {
            check(key.backupPolicy() == BackupPolicy.INCLUDE);
            if (key.type() == Boolean.class) { check(Boolean.FALSE.equals(key.defaultValue())); configured.put(key.id(), true); }
        }
        configured.put(MentionExtensionSettings.COMMAND.id(), "#all");
        configured.put(MentionExtensionSettings.POSITION.id(), "below");
        configured.put(MentionExtensionSettings.HIGHLIGHT_COLOR.id(), "#FF001122,#334455");
        configured.put(MentionExtensionSettings.NOTICE_COLOR.id(), "#112233,#445566,#778899");
        configured.put(MentionExtensionSettings.AVATAR_COLOR.id(), "#ABCDEF,#012345,#6789AB");
        for (boolean backup : new boolean[]{true, false})
            check(ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, configured, backup), backup).equals(configured));
        check(MentionExtensionSettings.HIGHLIGHT_COLOR.accepts("#FF001122,#334455"));
        check(!MentionExtensionSettings.HIGHLIGHT_COLOR.accepts("#112233,#445566,#778899"));
        check(!MentionExtensionSettings.NOTICE_COLOR.accepts("#112233,#445566"));
        check(!MentionExtensionSettings.AVATAR_COLOR.accepts("#112233,#445566"));
        var flags = List.of(MentionExtensionSettings.ENABLED, MentionExtensionSettings.ALL,
                MentionExtensionSettings.HIDDEN, MentionExtensionSettings.EMOJI, MentionExtensionSettings.HIGHLIGHT,
                MentionExtensionSettings.NOTICE, MentionExtensionSettings.AVATAR);
        // All independent switch combinations retain command/position/colours, including while hidden.
        for (int mask = 0; mask < (1 << flags.size()); mask++) {
            Map<String, Object> state = new HashMap<>(configured);
            for (int index = 0; index < flags.size(); index++) state.put(flags.get(index).id(), (mask & (1 << index)) != 0);
            for (boolean backup : new boolean[]{true, false})
                check(ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, state, backup), backup).equals(state));
            for (var key : MentionExtensionSettings.ALL_SETTINGS)
                if (key.type() != Boolean.class) check(state.get(key.id()).equals(configured.get(key.id())));
        }
        check(FeatureCatalog.enabled(schema, configured).size() == 2);
        ResourceBudget bytes = new ResourceBudget(32, 32, 1);
        try (BudgetCache<String, Integer> cache = new BudgetCache<>(bytes, "mention", 2)) {
            cache.put("expired", 1, 16); cache.put("live", 2, 16);
            cache.removeIf((key, value) -> value == 1);
            cache.put("new", 3, 16);
            check(cache.size() == 2 && cache.get("live") == 2 && cache.get("expired") == null);
        }
        System.out.println("PASS: mention command/token/recipient limit, ordered wire source, hidden/email/blank, labels, complete backup restoration, 128 independent flag combinations/hidden configuration retention and colour-stop validation, cache expiry capacity reuse");
    }
}