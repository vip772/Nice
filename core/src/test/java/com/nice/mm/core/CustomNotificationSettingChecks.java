package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.config.SettingKey;
import com.nice.mm.core.feature.CustomNotificationSettings;
import com.nice.mm.core.feature.CustomNotificationSettings.Rule;
import com.nice.mm.core.feature.FeatureBudget;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureResourcePlan;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Production rules, strict bounded JSON and real configuration/backup codec; no Android substitutes. */
public final class CustomNotificationSettingChecks {
    private static int assertions;
    private CustomNotificationSettingChecks() { }
    private static void check(boolean value) {
        assertions++;
        if (!value) throw new AssertionError("Notification setting assertion " + assertions);
    }
    private static void rejects(Runnable action) {
        assertions++;
        try { action.run(); throw new AssertionError("Invalid notification input accepted"); }
        catch (IllegalArgumentException expected) { /* Atomic rejection is required. */ }
    }
    private static Rule fullRule(String talker) {
        return new Rule("stable-id", talker, "群聊\"例子\\😀\n", true, false, false,
                CustomNotificationSettings.MODE_DND, false, false, false, true, true, true, false,
                true, true, "22:30", "6:15:09", "nice-media:" + "a".repeat(64) + ".mp3",
                true, true, " wxid_A；小明\nwxid_A ", "wxid_B,小红");
    }
    private static void defaultsAndPriority() {
        check(CustomNotificationSettings.ID.equals("custom_notification"));
        check(CustomNotificationSettings.TITLE.equals("自定义通知"));
        check(CustomNotificationSettings.ROUTE.equals("custom-notification"));
        check(CustomNotificationSettings.ALL_SETTINGS.size() == 5);
        check(!CustomNotificationSettings.ENABLED.defaultValue());
        Set<String> ids = new HashSet<>();
        for (var key : CustomNotificationSettings.ALL_SETTINGS) {
            check(ids.add(key.id()) && key.featureId().equals(CustomNotificationSettings.ID));
            check(key.backupPolicy() == BackupPolicy.INCLUDE && key.accepts(key.defaultValue()));
        }
        for (boolean group : new boolean[]{false, true}) for (boolean official : new boolean[]{false, true}) {
            Rule fallback = CustomNotificationSettings.defaultRule(group, official);
            check(!fallback.enabled() && fallback.group() == group && fallback.official() == official);
            check(fallback.mode() == CustomNotificationSettings.MODE_NOTIFY);
            check(fallback.vibrate() && fallback.sound() && fallback.markRead() && fallback.showDetail());
            check(!fallback.quickReply() && !fallback.quoteQuickReply() && !fallback.mergeByTalker()
                    && !fallback.ignoreWechatDnd() && !fallback.muteEnable() && !fallback.blockAtAll() && !fallback.blockAtMe());
            check(fallback.muteStart().equals("23:00:00") && fallback.muteEnd().equals("07:00:00"));
            check(fallback.onlyMembers().isEmpty() && fallback.blockMembers().isEmpty() && fallback.ringtone().isEmpty());
            check(CustomNotificationSettings.parseDefaultRule("", group, official).equals(fallback));
            check(CustomNotificationSettings.parseDefaultRule("{}", group, official).equals(fallback));
            check(CustomNotificationSettings.parseDefaultRule(CustomNotificationSettings.encodeDefaultRule(fallback, group, official), group, official).equals(fallback));
        }
        Rule added = CustomNotificationSettings.parseRules("[{\"talker\":\"room@chatroom\"}]").get(0);
        check(added.enabled() && added.group() && !added.official());
        check(added.id().equals(added.talker()) && added.label().equals(added.talker()));
        check(CustomNotificationSettings.parseRules("[{\"talker\":\"room@im.chatroom\",\"label\":\" \",\"id\":\"\"}]").get(0).group());
        check(CustomNotificationSettings.parseRules("[{\"talker\":\"gh_example\"}]").get(0).official() == false);
        check(CustomNotificationSettings.parseRules(" \n\t").isEmpty());
        check(CustomNotificationSettings.parseRules("[]").isEmpty());
        Rule privateRule = CustomNotificationSettings.parseDefaultRule("{\"enabled\":true,\"sound\":false}", false, false);
        Rule groupRule = CustomNotificationSettings.parseDefaultRule("{\"enabled\":true,\"quickReply\":true,\"blockAtAll\":true}", true, false);
        Rule officialRule = CustomNotificationSettings.parseDefaultRule("{\"enabled\":true,\"mergeByTalker\":true}", false, true);
        Rule exactDisabled = fullRule("room@chatroom");
        check(CustomNotificationSettings.effectiveRule(List.of(exactDisabled), privateRule, groupRule, officialRule, " room@chatroom ") == exactDisabled);
        Rule inherited = CustomNotificationSettings.effectiveRule(List.of(), privateRule, groupRule, officialRule, "room@chatroom");
        check(inherited.enabled() && inherited.group() && inherited.quickReply() && inherited.blockAtAll());
        check(inherited.id().equals("room@chatroom") && inherited.label().equals("room@chatroom"));
        check(inherited.onlyMembers().isEmpty() && inherited.blockMembers().isEmpty());
        check(!CustomNotificationSettings.effectiveRule(List.of(), privateRule, groupRule, officialRule, "friend").sound());
        for (String talker : List.of("gh_demo", "demo@app", "newsapp")) {
            Rule official = CustomNotificationSettings.effectiveRule(List.of(), privateRule, groupRule, officialRule, talker);
            check(official.official() && official.mergeByTalker() && !official.group());
        }
        Rule groupFirst = CustomNotificationSettings.effectiveRule(List.of(), privateRule, groupRule, officialRule, "gh_room@chatroom");
        check(groupFirst.group() && groupFirst.quickReply() && !groupFirst.mergeByTalker());
        for (String talker : List.of("", " ", "filehelper", "fmessage", "tmessage", "qqmail", "weixin",
                "floatbottle", "medianote", "medianote@chatroom", "masssend", "feedsapp", "blogapp")) {
            check(CustomNotificationSettings.effectiveRule(List.of(), privateRule, groupRule, officialRule, talker) == null);
        }
        check(CustomNotificationSettings.effectiveRule(List.of(), privateRule, groupRule, officialRule, null) == null);
        check(CustomNotificationSettings.isGroupTalker("r@im.chatroom") && !CustomNotificationSettings.isGroupTalker("r@openim"));
        check(CustomNotificationSettings.parseRules("[{\"talker\":\"legacy\"}]", true).get(0).ignoreWechatDnd());
        check(!CustomNotificationSettings.parseRules("[{\"talker\":\"legacy\",\"ignoreWechatDnd\":false}]", true).get(0).ignoreWechatDnd());
        check(CustomNotificationSettings.parseDefaultRule("", true, false, true).ignoreWechatDnd());
        check(!CustomNotificationSettings.parseDefaultRule("{\"ignoreWechatDnd\":false}", true, false, true).ignoreWechatDnd());
        Rule privateAt = CustomNotificationSettings.parseDefaultRule("{\"blockAtAll\":true,\"blockAtMe\":true}", false, false);
        check(!privateAt.blockAtAll() && !privateAt.blockAtMe());
    }
    /** The old PL global switch is an explicit parser input, never an inferred Nice setting. */
    private static void legacyFallbackCompatibility() {
        for (boolean legacy : new boolean[]{false, true}) {
            for (String explicit : List.of("", ",\"ignoreWechatDnd\":false", ",\"ignoreWechatDnd\":true")) {
                boolean expected = explicit.isEmpty() ? legacy : explicit.endsWith("true");
                String encoded = "[{\"talker\":\"legacy\",\"enabled\":false" + explicit + "}]";
                List<Rule> rules = CustomNotificationSettings.parseRules(encoded, legacy);
                check(rules.size() == 1 && !rules.get(0).enabled() && rules.get(0).ignoreWechatDnd() == expected);
                // Materializing the parsed rule makes the fallback explicit and portable.
                check(CustomNotificationSettings.parseRules(CustomNotificationSettings.encodeRules(rules)).equals(rules));
                for (int kind = 0; kind < 3; kind++) {
                    boolean group = kind == 1, official = kind == 2;
                    Rule template = CustomNotificationSettings.parseDefaultRule("{\"enabled\":true" + explicit + "}", group, official, legacy);
                    check(template.enabled() && template.ignoreWechatDnd() == expected);
                    check(CustomNotificationSettings.parseDefaultRule(CustomNotificationSettings.encodeDefaultRule(template, group, official),
                            group, official).equals(template));
                }
            }
        }
        check(!CustomNotificationSettings.effectiveRule(Map.of(CustomNotificationSettings.RULES.id(),
                "[{\"talker\":\"legacy\"}]"), "legacy").ignoreWechatDnd());
        rejects(() -> ConfigSchema.standard().validate(Map.of(CustomNotificationSettings.LEGACY_KEY_IGNORE_WECHAT_DND, true)));
    }
    private static void roundTrips() {
        Rule original = fullRule("test@chatroom");
        String encoded = CustomNotificationSettings.encodeRules(List.of(original));
        check(CustomNotificationSettings.parseRules(encoded).equals(List.of(original)));
        check(encoded.contains("\\\"") && encoded.contains("\\\\") && encoded.contains("\\n"));
        check(original.onlyMembers().equals("wxid_A,小明") && original.muteStart().equals("22:30:00"));
        check(original.muteEnd().equals("06:15:09"));
        // Independent source-shaped fixture exercises every one of the 23 public record components.
        String source = "[{\"id\":\"rule-id\",\"talker\":\"f\",\"label\":\"名称\",\"group\":true,\"official\":true,"
                + "\"enabled\":false,\"mode\":0,\"vibrate\":false,\"sound\":false,\"markRead\":false,"
                + "\"quickReply\":true,\"quoteQuickReply\":true,\"mergeByTalker\":true,\"showDetail\":false,"
                + "\"ignoreWechatDnd\":true,\"muteEnable\":true,\"muteStart\":\"1:02\",\"muteEnd\":\"03:04:05\","
                + "\"ringtone\":\"content:\\/\\/ringtone\",\"blockAtAll\":true,\"blockAtMe\":true,"
                + "\"onlyMembers\":\"A，B\",\"blockMembers\":\"C；D\"}]";
        Rule parsed = CustomNotificationSettings.parseRules(source).get(0);
        Rule expected = new Rule("rule-id", "f", "名称", true, true, false, 0, false, false, false,
                true, true, true, false, true, true, "01:02:00", "03:04:05", "content://ringtone", true, true, "A,B", "C,D");
        check(parsed.equals(expected));
        check(CustomNotificationSettings.parseRules(CustomNotificationSettings.encodeRules(List.of(parsed))).get(0).equals(expected));
        for (boolean official : new boolean[]{false, true}) {
            Rule template = CustomNotificationSettings.parseDefaultRule(CustomNotificationSettings.encodeDefaultRule(original, true, official), true, official);
            check(template.enabled() == original.enabled() && template.quickReply() && template.quoteQuickReply());
            check(template.onlyMembers().isEmpty() && template.blockMembers().isEmpty());
            check(template.blockAtAll() == !official && template.blockAtMe() == !official);
        }
        String longestId = "x".repeat(CustomNotificationSettings.MAX_ID_CHARS);
        Rule fallbackLabel = CustomNotificationSettings.parseRules("[{\"talker\":\"" + longestId + "\"}]").get(0);
        check(CustomNotificationSettings.parseRules(CustomNotificationSettings.encodeRules(List.of(fallbackLabel))).get(0).equals(fallbackLabel));
        check(CustomNotificationSettings.effectiveRule(List.of(), CustomNotificationSettings.defaultRule(false, false),
                CustomNotificationSettings.defaultRule(true, false), CustomNotificationSettings.defaultRule(false, true), longestId).label().equals(longestId));
        check(CustomNotificationSettings.parseRules("[{\"talker\":\"emoji\\ud83d\\ude00\"}]").get(0).talker().equals("emoji😀"));
        Rule unicodeTrimmed = CustomNotificationSettings.parseRules("[{\"talker\":\"\\u00a0friend\\u3000\",\"label\":\"\\u00a0\"}]").get(0);
        check(unicodeTrimmed.talker().equals("friend") && unicodeTrimmed.label().equals("friend"));
        rejects(() -> CustomNotificationSettings.parseRules("[{\"talker\":\"friend\\u0000\"}]"));
    }
    private static void validationAndCapacity() {
        for (String bad : List.of("null", "{}", "[null]", "[{}]", "[{\"talker\":\" \"}]", "[1]", "[[]]",
                "[{\"talker\":\"x\"},]", "[{\"talker\":\"x\",}]", "[] trailing", "[\"x\"]",
                "[{\"talker\":\"x\",\"other\":true}]", "[{\"talker\":\"x\",\"talker\":\"y\"}]",
                "[{\"talker\":\"x\",\"t\\u0061lker\":\"y\"}]",
                "[{\"talker\":\"x\",\"mode\":2}]", "[{\"talker\":\"x\",\"mode\":-1}]",
                "[{\"talker\":\"x\",\"mode\":1.0}]", "[{\"talker\":\"x\",\"mode\":01}]",
                "[{\"talker\":\"x\",\"mode\":1e0}]", "[{\"talker\":\"x\",\"mode\":999999999999999999}]",
                "[{\"talker\":\"x\",\"enabled\":\"true\"}]", "[{\"talker\":\"x\",\"ringtone\":null}]",
                "[{\"talker\":\"x\",\"label\":true}]", "[{\"talker\":\"x\",\"sound\":0}]",
                "[{\"talker\":\"x\\u0000\"}]", "[{\"talker\":\"x\\ud800\"}]", "[{\"talker\":\"x\\udc00\"}]",
                "[{\"talker\":\"x\\uＦＦＦＦ\"}]", "[{\"talker\":\"line\nbreak\"}]")) {
            if (CustomNotificationSettings.RULES.accepts(bad)) throw new AssertionError("Malformed fixture accepted: " + bad);
            assertions++;
            rejects(() -> CustomNotificationSettings.parseRules(bad));
        }
        rejects(() -> CustomNotificationSettings.parseRules(null));
        rejects(() -> CustomNotificationSettings.encodeRules(null));
        rejects(() -> CustomNotificationSettings.parseDefaultRule(null, true, false));
        for (String bad : List.of("[]", "null", "{\"enabled\":null}", "{\"blockAtAll\":\"yes\"}",
                "{\"enabled\":true,\"enabled\":false}", "{\"onlyMembers\":\"x\"}")) {
            check(!CustomNotificationSettings.DEFAULT_PRIVATE.accepts(bad));
            rejects(() -> CustomNotificationSettings.parseDefaultRule(bad, false, false));
        }
        List<Rule> full = new ArrayList<>();
        List<String> compact = new ArrayList<>();
        for (int index = 0; index < CustomNotificationSettings.MAX_RULES; index++) {
            full.add(CustomNotificationSettings.newRule("friend_" + index, "friend_" + index, false, false));
            compact.add("{\"talker\":\"friend_" + index + "\"}");
        }
        String atLimit = "[" + String.join(",", compact) + "]";
        check(CustomNotificationSettings.parseRules(atLimit).equals(full));
        // Expanding every default into all 23 fields can hit the byte limit before the count limit.
        // The rejected edit must never silently trim the 1024 input rules.
        rejects(() -> CustomNotificationSettings.encodeRules(full));
        List<Rule> smaller = List.copyOf(full.subList(0, 256));
        check(CustomNotificationSettings.parseRules(CustomNotificationSettings.encodeRules(smaller)).equals(smaller));
        full.add(CustomNotificationSettings.newRule("overflow", "overflow", false, false));
        rejects(() -> CustomNotificationSettings.encodeRules(full));
        String rawOverflow = "[" + String.join(",", full.stream().map(rule -> "{\"talker\":\"" + rule.talker() + "\"}").toList()) + "]";
        rejects(() -> CustomNotificationSettings.parseRules(rawOverflow));
        Rule duplicate = CustomNotificationSettings.newRule("same", "相同", false, false);
        Rule differentDuplicate = fullRule("same");
        check(CustomNotificationSettings.parseRules(CustomNotificationSettings.encodeRules(List.of(duplicate, differentDuplicate))).equals(List.of(duplicate)));
        Rule firstDisabled = CustomNotificationSettings.parseRules("[{\"talker\":\"same\",\"enabled\":false},{\"talker\":\"same\",\"enabled\":true}]").get(0);
        check(!firstDisabled.enabled());
        check(CustomNotificationSettings.parseRules("[{\"talker\":\"same\"},{\"talker\":\" same \"}]").size() == 1);
        String exactBytes = " ".repeat(CustomNotificationSettings.MAX_JSON_BYTES - 2) + "[]";
        check(CustomNotificationSettings.RULES.accepts(exactBytes));
        check(!CustomNotificationSettings.RULES.accepts(" " + exactBytes));
        String defaultBytes = " ".repeat(CustomNotificationSettings.MAX_DEFAULT_JSON_BYTES - 2) + "{}";
        check(CustomNotificationSettings.DEFAULT_GROUP.accepts(defaultBytes));
        check(!CustomNotificationSettings.DEFAULT_GROUP.accepts(" " + defaultBytes));
        String chinese = "中".repeat(CustomNotificationSettings.MAX_RINGTONE_CHARS);
        List<String> utf8Rows = new ArrayList<>();
        for (int index = 0; index < 32; index++) utf8Rows.add("{\"talker\":\"u" + index + "\",\"ringtone\":\"" + chinese + "\"}");
        String utf8Overflow = "[" + String.join(",", utf8Rows) + "]";
        check(utf8Overflow.length() < CustomNotificationSettings.MAX_JSON_BYTES);
        check(!CustomNotificationSettings.RULES.accepts(utf8Overflow));
        rejects(() -> CustomNotificationSettings.parseRules(utf8Overflow));
        rejects(() -> CustomNotificationSettings.parseRules("[{\"talker\":\"" + "x".repeat(513) + "\"}]"));
        rejects(() -> CustomNotificationSettings.parseRules("[{\"talker\":\"x\",\"label\":\"" + "n".repeat(257) + "\"}]"));
        rejects(() -> CustomNotificationSettings.parseRules("[{\"talker\":\"x\",\"ringtone\":\"" + "r".repeat(4097) + "\"}]"));
    }
    private static void timesAndMembers() {
        check(CustomNotificationSettings.parseTimeToSecond("00:00") == 0);
        check(CustomNotificationSettings.parseTimeToSecond("23:59:59") == 86399);
        check(CustomNotificationSettings.normalizeTime(" 7:05 ", "fallback").equals("07:05:00"));
        check(CustomNotificationSettings.normalizeTime("invalid", "23:00:00").equals("23:00:00"));
        check(CustomNotificationSettings.parseTimeToSecond("12:34:bad") == 12 * 3600 + 34 * 60);
        Rule normalized = CustomNotificationSettings.parseRules("[{\"talker\":\"time\",\"muteStart\":\"25:00\",\"muteEnd\":\"bad\"}]").get(0);
        check(normalized.muteStart().equals(CustomNotificationSettings.DEFAULT_MUTE_START)
                && normalized.muteEnd().equals(CustomNotificationSettings.DEFAULT_MUTE_END));
        check(CustomNotificationSettings.parseDefaultRule("{\"muteStart\":\"bad\"}", true, false).muteStart().equals(CustomNotificationSettings.DEFAULT_MUTE_START));
        for (String invalid : List.of("", "24:00", "23:60", "1:2:60", "1", "1:2:3:4"))
            check(CustomNotificationSettings.parseTimeToSecond(invalid) == -1);
        check(CustomNotificationSettings.splitMemberRules(null).isEmpty());
        check(CustomNotificationSettings.normalizeMemberRules(" A，B；A; C\nD ").equals("A,B,C,D"));
        check(CustomNotificationSettings.normalizeMemberRules("\u00a0A\u3000，B").equals("A,B"));
        check(CustomNotificationSettings.memberRuleMatches("WXID_A", "wxid_a", null, null));
        check(CustomNotificationSettings.memberRuleMatches("alice", "wxid_alice", null, null));
        check(CustomNotificationSettings.memberRuleMatches("wxid_alice_123", "wxid_alice", null, null));
        check(CustomNotificationSettings.memberRuleMatches("小明", "other", "群里小明", null));
        check(CustomNotificationSettings.memberRuleMatches("Alice", null, null, "alice: message"));
        check(CustomNotificationSettings.memberRuleMatches("小明", null, null, "小明：消息"));
        check(!CustomNotificationSettings.memberRuleMatches("Alice", null, null, "someone alice: message"));
        check(!CustomNotificationSettings.memberRuleMatches("", "someone", "someone", "message"));
        check(!CustomNotificationSettings.memberRuleMatches("other", null, null, null));
        check(CustomNotificationSettings.splitMemberRules("A|B").equals(Set.of("A|B")));
        check(CustomNotificationSettings.memberRuleMatches("A|B", "A", "", "")); // Source symmetric substring behavior.
        List<String> members = new ArrayList<>();
        for (int index = 0; index < CustomNotificationSettings.MAX_MEMBERS; index++) members.add(String.format(java.util.Locale.ROOT, "wxid_%024d", index));
        String fullMembers = String.join(",", members);
        check(CustomNotificationSettings.splitMemberRules(fullMembers).size() == 1000);
        Rule fullGroup = CustomNotificationSettings.parseRules("[{\"talker\":\"full@chatroom\",\"onlyMembers\":\"" + fullMembers
                + "\",\"blockMembers\":\"" + fullMembers + "\"}]").get(0);
        String groupEncoded = CustomNotificationSettings.encodeRules(List.of(fullGroup));
        check(CustomNotificationSettings.parseRules(groupEncoded).equals(List.of(fullGroup)));
        check(CustomNotificationSettings.splitMemberRules(fullGroup.onlyMembers()).size() == 1000
                && CustomNotificationSettings.splitMemberRules(fullGroup.blockMembers()).size() == 1000);
        System.out.println("notification_member_fixture_count=1000 member_chars=" + fullMembers.length()
                + " dual_list_json_bytes=" + groupEncoded.getBytes(java.nio.charset.StandardCharsets.UTF_8).length
                + " max_rules=" + CustomNotificationSettings.MAX_RULES + " compact_rule_limit=1024");
        String memberBytes = " ".repeat(CustomNotificationSettings.MAX_MEMBER_CHARS - 1) + "x";
        check(CustomNotificationSettings.normalizeMemberRules(memberBytes).equals("x"));
        members.add("overflow");
        rejects(() -> CustomNotificationSettings.normalizeMemberRules(String.join(",", members)));
        rejects(() -> CustomNotificationSettings.normalizeMemberRules(" ".repeat(CustomNotificationSettings.MAX_MEMBER_CHARS) + "x"));
        rejects(() -> CustomNotificationSettings.normalizeMemberRules("x".repeat(CustomNotificationSettings.MAX_ID_CHARS + 1)));
    }
    private static void ringtoneReferences() {
        String actual = "nice-media:" + "a".repeat(64) + ".mp3";
        String decoy = "nice-media:" + "b".repeat(64) + ".mp3";
        String privateTone = "nice-media:" + "c".repeat(64);
        String groupTone = "nice-media:" + "d".repeat(64) + ".ogg";
        String officialTone = "nice-media:" + "e".repeat(64) + ".wav";
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(CustomNotificationSettings.ENABLED.id(), false);
        values.put(CustomNotificationSettings.RULES.id(), "[{\"talker\":\"friend\",\"label\":\"" + decoy
                + "\",\"enabled\":false,\"onlyMembers\":\"" + decoy + "\",\"blockMembers\":\"" + decoy
                + "\",\"ringtone\":\"" + actual + "\"},{\"talker\":\"external\",\"ringtone\":\"content://ringtone\"}]");
        values.put(CustomNotificationSettings.DEFAULT_PRIVATE.id(), "{\"ringtone\":\"" + privateTone + "\"}");
        values.put(CustomNotificationSettings.DEFAULT_GROUP.id(), "{\"ringtone\":\"" + groupTone + "\"}");
        values.put(CustomNotificationSettings.DEFAULT_OFFICIAL.id(), "{\"ringtone\":\"" + officialTone + "\"}");
        check(CustomNotificationSettings.ringtoneReferences(values).equals(Set.of(actual, privateTone, groupTone, officialTone)));
        check(!CustomNotificationSettings.ringtoneReferences(values).contains(decoy));
        check(CustomNotificationSettings.ringtoneReferences(Map.of()).isEmpty());
        check(CustomNotificationSettings.ringtoneReferences(Map.of("custom_notification.decoy", decoy)).isEmpty());
        for (String bad : List.of("nice-media:missing", actual + ".extra", actual + "/tail", actual + " ",
                "nice-media:" + "A".repeat(64) + ".mp3")) {
            rejects(() -> CustomNotificationSettings.parseRules("[{\"talker\":\"invalid\",\"ringtone\":\"" + bad + "\"}]"));
        }
        Map<String, Object> wrongType = new HashMap<>(values);
        wrongType.put(CustomNotificationSettings.RULES.id(), false);
        rejects(() -> CustomNotificationSettings.ringtoneReferences(wrongType));
        rejects(() -> CustomNotificationSettings.ringtoneReferences(null));
        String legacy = "[{\"talker\":\"legacy\"},{\"talker\":\"override\",\"ignoreWechatDnd\":false}]";
        List<Rule> upgraded = CustomNotificationSettings.parseRules(legacy, true);
        check(CustomNotificationSettings.parseRules(CustomNotificationSettings.encodeRules(upgraded)).equals(upgraded));
        check(upgraded.get(0).ignoreWechatDnd() && !upgraded.get(1).ignoreWechatDnd());
    }

    private static void adapterBudget() throws Exception {
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        check(plan.modifyingPartitions().get("avatar_shape_sharing") == 7);
        check(plan.handlePartitions().get("avatar_shape_sharing") == 7L);
        var handles = new com.nice.mm.core.lifecycle.ResourceBudget(plan.handlePartitions());
        var lease = handles.reserve("avatar_shape_sharing", 7);
        try {
            check(handles.used("avatar_shape_sharing") == 7);
            try { handles.reserve("avatar_shape_sharing", 1); throw new AssertionError("Shared adapter over-capacity accepted"); }
            catch (java.util.concurrent.RejectedExecutionException expected) { assertions++; }
        } finally { lease.close(); }
        check(handles.used() == 0);
        String reserved = "avatar_shape_sharing";
        var key = new SettingKey<>(reserved + ".enabled", reserved, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
        var reservedDefinition = new com.nice.mm.core.feature.FeatureDefinition(reserved, "reserved", "reserved", "reserved",
                key, List.of(key), Set.of("com.tencent.mm"), Set.of(3180L), 1,
                new FeatureBudget(0, 1, 0, 0, 0, 0, 0, 0, 0, 0));
        rejects(() -> new FeatureResourcePlan(List.of(reservedDefinition)));
    }

    private static void declaredBudgetBoundaries() throws Exception {
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        String owner = CustomNotificationSettings.ID;
        List<java.util.function.ToLongFunction<FeatureBudget>> fields = List.of(
                FeatureBudget::handles, FeatureBudget::ownedHandles, FeatureBudget::taskSlots,
                FeatureBudget::cacheEntries, FeatureBudget::cacheBytes, FeatureBudget::capabilityLeases,
                FeatureBudget::afterTargets, FeatureBudget::modifyingTargets);
        for (var field : fields) {
            var budget = new com.nice.mm.core.lifecycle.ResourceBudget(plan.partitions(field));
            long limit = field.applyAsLong(plan.budget(owner));
            var exact = budget.reserve(owner, limit);
            try {
                check(budget.used(owner) == limit);
                try { budget.reserve(owner, 1); throw new AssertionError("Notification partition overflow accepted"); }
                catch (java.util.concurrent.RejectedExecutionException expected) { assertions++; }
                check(budget.used(owner) == limit);
            } finally { exact.close(); }
            check(budget.used() == 0);
        }
        long remaining = FeatureResourcePlan.MAX_CACHE_BYTES - plan.total(FeatureBudget::cacheBytes);
        check(remaining == 32L * 1024 && FeatureResourcePlan.MAX_CACHE_BYTES == 528L * 1024 * 1024
                + com.nice.mm.core.feature.GroupMemberHistorySettings.STATE_BYTES
                + com.nice.mm.core.feature.FloatingGroupStatisticsSettings.FRIEND_DIRECT_STATE_BYTES
                + 6L * 1024 * 1024 + com.nice.mm.core.feature.GroupLeaveMonitorSettings.STATE_BYTES + com.nice.mm.core.feature.GroupRenameMonitorSettings.STATE_BYTES + com.nice.mm.core.feature.ChatToolbarSettings.STATE_BYTES
                + com.nice.mm.core.feature.VoiceToTextSettings.STATE_BYTES
                + com.nice.mm.core.feature.VoicePreviewSettings.STATE_BYTES
                + com.nice.mm.core.feature.GroupNicknameWidthSettings.STATE_BYTES
                + com.nice.mm.core.feature.ChatVoiceSaveSettings.STATE_BYTES
                + com.nice.mm.core.feature.MultiVoiceForwardSettings.STATE_BYTES
                + com.nice.mm.core.feature.MultiVoiceMergeSettings.STATE_BYTES
                + com.nice.mm.core.feature.NewGroupMuteSettings.STATE_BYTES + com.nice.mm.core.feature.HomeCapsuleSettings.STATE_BYTES);
        String id = "notification_capacity_probe";
        var key = new SettingKey<>(id + ".enabled", id, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
        var definitions = new ArrayList<>(FeatureDefinitions.all());
        definitions.add(new com.nice.mm.core.feature.FeatureDefinition(id, id, id, id, key, List.of(key),
                Set.of("com.tencent.mm"), Set.of(3180L), 1, new FeatureBudget(0, 1, 0, 0, 0, remaining == 0 ? 0 : 1, remaining, 0, 0, 0)));
        check(new FeatureResourcePlan(definitions).total(FeatureBudget::cacheBytes) == FeatureResourcePlan.MAX_CACHE_BYTES);
        definitions.set(definitions.size() - 1, new com.nice.mm.core.feature.FeatureDefinition(id, id, id, id,
                key, List.of(key), Set.of("com.tencent.mm"), Set.of(3180L), 1,
                new FeatureBudget(0, 1, 0, 0, 0, 1, remaining + 1, 0, 0, 0)));
        rejects(() -> new FeatureResourcePlan(definitions));
    }

    /** TaskOwner.done runs before its final removal: two blocked exit tails still consume admission. */
    private static void taskTailAccounting() throws Exception {
        var entered = new java.util.concurrent.CountDownLatch(2);
        var release = new java.util.concurrent.CountDownLatch(1);
        var tasks = new com.nice.mm.core.lifecycle.SharedTasks(2, Map.of(CustomNotificationSettings.ID, 8L));
        var owner = tasks.open(CustomNotificationSettings.ID, 8, failure -> {
            entered.countDown();
            boolean interrupted = false;
            for (;;) {
                try { release.await(); break; }
                catch (InterruptedException expected) { interrupted = true; }
            }
            if (interrupted) Thread.currentThread().interrupt();
        });
        try {
            for (int index = 0; index < 2; index++) owner.submit(() -> { throw new IllegalStateException("Expected exit-tail probe"); });
            check(entered.await(5, java.util.concurrent.TimeUnit.SECONDS));
            check(owner.size() == 2);
            for (int index = 0; index < 6; index++) owner.submit(() -> { });
            check(owner.size() == 8 && tasks.queued() == 6);
            try { owner.submit(() -> { }); throw new AssertionError("Ninth notification task admitted"); }
            catch (java.util.concurrent.RejectedExecutionException expected) { assertions++; }
            owner.close();
            check(owner.size() == 2);
            try { tasks.open(CustomNotificationSettings.ID, 8, ignored -> { }); throw new AssertionError("Unfinished generation bypassed"); }
            catch (java.util.concurrent.RejectedExecutionException expected) { assertions++; }
            release.countDown();
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
            while (owner.size() != 0 && System.nanoTime() < deadline) Thread.yield();
            check(owner.size() == 0);
            var next = tasks.open(CustomNotificationSettings.ID, 8, ignored -> { });
            check(!next.isClosed());
            next.close();
        } finally {
            release.countDown();
            owner.close();
            tasks.close();
            check(tasks.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS));
        }
    }

    private static void persistenceAndMetadata() throws Exception {
        ConfigSchema schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream().filter(item -> item.id().equals(CustomNotificationSettings.ID)).findFirst().orElseThrow();
        check(definition.title().equals(CustomNotificationSettings.TITLE) && definition.route().equals(CustomNotificationSettings.ROUTE));
        check(definition.settings().equals(CustomNotificationSettings.ALL_SETTINGS));
        check(!definition.enabledIn(schema.defaults()));
        check(definition.processes().equals(Set.of("com.tencent.mm")) && definition.versions().equals(Set.of(3180L)));
        check(definition.resourceLimit() == 24);
        check(definition.budget().equals(new FeatureBudget(5, 21, 9, 0, 8, 65, 32L * 1024 * 1024, 2, 2, 0)));
        check(CustomNotificationSettings.STATE_BYTES == 16L * 1024 * 1024);
        check(CustomNotificationSettings.MAX_IMAGES == 64 && CustomNotificationSettings.SINGLE_IMAGE_BYTES == 256L * 1024);
        check(CustomNotificationSettings.CACHE_ENTRIES == 65 && CustomNotificationSettings.CACHE_BYTES == 32L * 1024 * 1024);
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        long cacheBytes = plan.total(FeatureBudget::cacheBytes);
        check(cacheBytes <= FeatureResourcePlan.MAX_CACHE_BYTES);
        System.out.println("notification_cache_before_bytes=" + (cacheBytes - definition.budget().cacheBytes())
                + " after_bytes=" + cacheBytes + " ceiling_bytes=" + FeatureResourcePlan.MAX_CACHE_BYTES
                + " remaining_bytes=" + (FeatureResourcePlan.MAX_CACHE_BYTES - cacheBytes));
        check(FeatureCatalog.search("自定义通知").stream().anyMatch(entry -> entry.id().equals(CustomNotificationSettings.ID)));
        Map<String, Object> values = new LinkedHashMap<>(schema.defaults());
        values.put(CustomNotificationSettings.ENABLED.id(), true);
        values.put(CustomNotificationSettings.RULES.id(), CustomNotificationSettings.encodeRules(List.of(fullRule("room@chatroom"))));
        values.put(CustomNotificationSettings.DEFAULT_PRIVATE.id(), "{\"enabled\":true,\"sound\":false}");
        values.put(CustomNotificationSettings.DEFAULT_GROUP.id(), "{\"enabled\":true,\"blockAtAll\":true}");
        values.put(CustomNotificationSettings.DEFAULT_OFFICIAL.id(), "{\"enabled\":true,\"mergeByTalker\":true}");
        for (boolean backup : new boolean[]{false, true}) {
            Map<String, Object> restored = ConfigCodec.decode(schema, ConfigCodec.encode(schema, values, backup), backup);
            for (var key : CustomNotificationSettings.ALL_SETTINGS) check(restored.get(key.id()).equals(values.get(key.id())));
            check(!CustomNotificationSettings.effectiveRule(restored, "room@chatroom").enabled());
            check(!CustomNotificationSettings.effectiveRule(restored, "friend").sound());
            check(CustomNotificationSettings.effectiveRule(restored, "other@chatroom").blockAtAll());
            check(CustomNotificationSettings.effectiveRule(restored, "gh_demo").mergeByTalker());
        }
        var oldSchema = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(item -> !item.id().equals(CustomNotificationSettings.ID)).toList());
        Map<String, Object> oldRestored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(oldSchema, Map.of(), true), true);
        for (var key : CustomNotificationSettings.ALL_SETTINGS) check(oldRestored.get(key.id()).equals(key.defaultValue()));
        Map<String, Object> largest = new HashMap<>(values);
        largest.put(CustomNotificationSettings.RULES.id(), " ".repeat(CustomNotificationSettings.MAX_JSON_BYTES - 2) + "[]");
        for (var key : List.of(CustomNotificationSettings.DEFAULT_PRIVATE, CustomNotificationSettings.DEFAULT_GROUP,
                CustomNotificationSettings.DEFAULT_OFFICIAL))
            largest.put(key.id(), " ".repeat(CustomNotificationSettings.MAX_DEFAULT_JSON_BYTES - 2) + "{}");
        for (boolean backup : new boolean[]{false, true}) {
            byte[] maximumEncoded = ConfigCodec.encode(schema, largest, backup);
            check(maximumEncoded.length > 65535 && maximumEncoded.length <= ConfigCodec.MAX_BYTES);
            Map<String, Object> maximumRestored = ConfigCodec.decode(schema, maximumEncoded, backup);
            for (var key : CustomNotificationSettings.ALL_SETTINGS) check(maximumRestored.get(key.id()).equals(largest.get(key.id())));
        }
        // Produce a checksummed but semantically corrupt backup using an intentionally permissive schema.
        List<SettingKey<?>> loose = new ArrayList<>();
        for (var key : CustomNotificationSettings.ALL_SETTINGS) {
            if (key == CustomNotificationSettings.ENABLED) loose.add(key);
            else loose.add(new SettingKey<>(key.id(), key.featureId(), String.class, "", 1, BackupPolicy.INCLUDE, text -> true));
        }
        Map<String, Object> corrupt = new HashMap<>();
        corrupt.put(CustomNotificationSettings.RULES.id(), "[{\"talker\":\"x\"},null]");
        byte[] encoded = ConfigCodec.encode(new ConfigSchema(loose), corrupt, true);
        Map<String, Object> before = Map.copyOf(values);
        try {
            ConfigCodec.decode(schema, encoded, true);
            throw new AssertionError("Corrupt notification backup accepted");
        } catch (IOException expected) { check(values.equals(before)); }
        Map<String, Object> invalidValues = new HashMap<>(values);
        invalidValues.put(CustomNotificationSettings.DEFAULT_GROUP.id(), "{\"enabled\":\"yes\"}");
        rejects(() -> schema.validate(invalidValues));
        check(values.equals(before));
    }
    public static void main(String[] args) throws Exception {
        boolean modelOnly = args.length == 1 && args[0].equals("--model-only");
        if (args.length > 0 && !modelOnly) throw new IllegalArgumentException("Unknown settings check argument");
        defaultsAndPriority(); legacyFallbackCompatibility(); roundTrips(); validationAndCapacity(); timesAndMembers(); ringtoneReferences();
        if (!modelOnly) { adapterBudget(); declaredBudgetBoundaries(); taskTailAccounting(); persistenceAndMetadata(); }
        System.out.println("PASS notification settings: " + assertions + " assertions; 23-field source fixtures/defaults, exact-disabled precedence, 3 templates, legacy fallback, strict bounded JSON/UTF-8, first-rule precedence, 1024/1025 rule and 1000/1001 member capacity, dual full-group lists/member text limits, member/time semantics"
                + (modelOnly ? "; model only" : "; INCLUDE backup and corrupt-input refusal, catalog/resource metadata"));
    }
}
