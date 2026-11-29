package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Portable notification rules. Invalid persisted input is refused atomically, never truncated. */
public final class CustomNotificationSettings {
    public static final String ID = "custom_notification";
    public static final String TITLE = "自定义通知";
    public static final String ROUTE = "custom-notification";
    public static final int MODE_DND = 0;
    public static final int MODE_NOTIFY = 1;
    public static final String DEFAULT_MUTE_START = "23:00:00";
    public static final String DEFAULT_MUTE_END = "07:00:00";
    // Structural limits coexist with the JSON/config byte limits; the first exceeded bound rejects atomically.
    public static final int MAX_RULES = 1024;
    public static final int MAX_JSON_BYTES = 256 * 1024;
    public static final int MAX_DEFAULT_JSON_BYTES = 32 * 1024;
    public static final int MAX_ID_CHARS = 512;
    public static final int MAX_LABEL_CHARS = 256;
    public static final int MAX_RINGTONE_CHARS = 4096;
    /** Imported notification audio has the same disk bound during save, export and restore. */
    public static final long MAX_RINGTONE_BYTES = 5L * 1024 * 1024;
    /** Full 3180 group selection; typical 1000-member ID lists fit while total JSON stays bounded. */
    public static final int MAX_MEMBER_CHARS = 64 * 1024;
    public static final int MAX_MEMBERS = 1000;
    /** Fixed metadata/queue/decoder scratch reservation; native Bitmap aliases are charged separately. */
    public static final long STATE_BYTES = 16L * 1024 * 1024;
    public static final int MAX_IMAGES = 64;
    public static final long SINGLE_IMAGE_BYTES = 256L * 1024;
    public static final int CACHE_ENTRIES = 1 + MAX_IMAGES;
    public static final long CACHE_BYTES = STATE_BYTES + MAX_IMAGES * SINGLE_IMAGE_BYTES;
    private static final String MEDIA_PREFIX = "nice-media:";
    private static final java.util.regex.Pattern MEDIA_REFERENCE =
            java.util.regex.Pattern.compile("nice-media:[a-f0-9]{64}(\\.[a-z0-9]{1,10})?");
    /** Migration callers pass the old value to the explicit legacy-fallback overloads. */
    public static final String LEGACY_KEY_IGNORE_WECHAT_DND = "custom_notification_ignore_wechat_dnd";

    private static final Set<String> COMMON_FIELDS = Set.of("enabled", "mode", "vibrate", "sound", "markRead",
            "quickReply", "quoteQuickReply", "mergeByTalker", "showDetail", "ignoreWechatDnd", "muteEnable",
            "muteStart", "muteEnd", "ringtone", "blockAtAll", "blockAtMe");
    private static final Set<String> RULE_FIELDS;
    private static final Set<String> SYSTEM_TALKERS = Set.of("filehelper", "fmessage", "tmessage", "qqmail",
            "weixin", "floatbottle", "medianote", "medianote@chatroom", "masssend", "feedsapp", "blogapp");
    static {
        Set<String> fields = new HashSet<>(COMMON_FIELDS);
        fields.addAll(Set.of("id", "talker", "label", "group", "official", "onlyMembers", "blockMembers"));
        RULE_FIELDS = Set.copyOf(fields);
    }
    public static final SettingKey<Boolean> ENABLED = key("enabled", Boolean.class, false, value -> true);
    public static final SettingKey<String> RULES = key("rules", String.class, "", CustomNotificationSettings::validRules);
    public static final SettingKey<String> DEFAULT_PRIVATE = key("default_private", String.class, "",
            value -> validDefault(value, false, false));
    public static final SettingKey<String> DEFAULT_GROUP = key("default_group", String.class, "",
            value -> validDefault(value, true, false));
    public static final SettingKey<String> DEFAULT_OFFICIAL = key("default_official", String.class, "",
            value -> validDefault(value, false, true));
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, RULES, DEFAULT_PRIVATE,
            DEFAULT_GROUP, DEFAULT_OFFICIAL);

    /** Field names and order intentionally match the source and the shared UI/runtime contract. */
    public record Rule(String id, String talker, String label, boolean group, boolean official, boolean enabled,
                       int mode, boolean vibrate, boolean sound, boolean markRead, boolean quickReply,
                       boolean quoteQuickReply, boolean mergeByTalker, boolean showDetail, boolean ignoreWechatDnd,
                       boolean muteEnable, String muteStart, String muteEnd, String ringtone, boolean blockAtAll,
                       boolean blockAtMe, String onlyMembers, String blockMembers) {
        public Rule {
            requireText(talker, MAX_ID_CHARS);
            talker = trim(talker);
            requireIdentity(talker);
            requireText(id, MAX_ID_CHARS);
            id = trim(id).isEmpty() ? talker : id;
            requireIdentity(id);
            requireText(label, MAX_ID_CHARS);
            if (label.length() > MAX_LABEL_CHARS && !label.equals(talker)) throw invalid("label capacity");
            label = trim(label).isEmpty() ? talker : label;
            // An opaque host identity remains a valid fallback even beyond the display-label limit.
            if (mode != MODE_DND && mode != MODE_NOTIFY) throw invalid("mode");
            requireText(muteStart, MAX_MEMBER_CHARS);
            requireText(muteEnd, MAX_MEMBER_CHARS);
            muteStart = normalizeTime(muteStart, DEFAULT_MUTE_START);
            muteEnd = normalizeTime(muteEnd, DEFAULT_MUTE_END);
            requireText(ringtone, MAX_RINGTONE_CHARS);
            if (ringtone.startsWith(MEDIA_PREFIX) && !MEDIA_REFERENCE.matcher(ringtone).matches())
                throw invalid("ringtone reference");
            onlyMembers = normalizeMemberRules(onlyMembers);
            blockMembers = normalizeMemberRules(blockMembers);
        }
    }

    private CustomNotificationSettings() { }

    private static <T> SettingKey<T> key(String name, Class<T> type, T fallback, Predicate<T> validator) {
        return new SettingKey<>(ID + "." + name, ID, type, fallback, 1, BackupPolicy.INCLUDE, validator);
    }

    public static Rule newRule(String talker, String label, boolean group, boolean official) {
        return new Rule(talker, talker, label, group, official, true, MODE_NOTIFY, true, true, true,
                false, false, false, true, false, false, DEFAULT_MUTE_START, DEFAULT_MUTE_END, "",
                false, false, "", "");
    }

    public static Rule defaultRule(boolean group, boolean official) {
        String kind = official ? "official" : group ? "group" : "private";
        String talker = "__nice_custom_notification_default_" + kind + "__";
        String label = official ? "默认公众号通知" : group ? "默认群聊通知" : "默认私聊通知";
        return new Rule(talker, talker, label, group, official, false, MODE_NOTIFY, true, true, true,
                false, false, false, true, false, false, DEFAULT_MUTE_START, DEFAULT_MUTE_END, "",
                false, false, "", "");
    }

    public static List<Rule> parseRules(String encoded) { return parseRules(encoded, false); }

    /** Only a missing ignoreWechatDnd field inherits the legacy global switch. */
    public static List<Rule> parseRules(String encoded, boolean legacyIgnoreWechatDnd) {
        Json reader = new Json(encoded, MAX_JSON_BYTES);
        if (reader.empty()) return List.of();
        reader.expect('[');
        List<Rule> rules = new ArrayList<>();
        Set<String> talkers = new HashSet<>();
        if (!reader.take(']')) {
            do {
                Map<String, Object> object = reader.object(RULE_FIELDS);
                String rawTalker = text(object, "talker", "");
                requireText(rawTalker, MAX_ID_CHARS);
                String talker = trim(rawTalker);
                requireIdentity(talker);
                Rule rule = fromObject(object, text(object, "id", talker), talker,
                        text(object, "label", talker), bool(object, "group", isGroupTalker(talker)),
                        bool(object, "official", false), true, false, legacyIgnoreWechatDnd);
                if (talkers.add(rule.talker())) {
                    if (rules.size() == MAX_RULES) throw invalid("rule capacity");
                    rules.add(rule);
                }
            } while (reader.take(','));
            reader.expect(']');
        }
        reader.finish();
        return List.copyOf(rules);
    }

    public static String encodeRules(List<Rule> rules) {
        if (rules == null) throw invalid("missing rules");
        StringBuilder encoded = new StringBuilder("[");
        Set<String> talkers = new HashSet<>();
        for (Rule rule : rules) {
            if (rule == null) throw invalid("missing rule");
            if (!talkers.add(rule.talker())) continue;
            if (talkers.size() > MAX_RULES) throw invalid("rule capacity");
            if (encoded.length() > 1) encoded.append(',');
            appendObject(encoded, rule, false, rule.group(), rule.official());
            if (encoded.length() > MAX_JSON_BYTES) throw invalid("JSON capacity");
        }
        encoded.append(']');
        return checkedEncoding(encoded, MAX_JSON_BYTES);
    }

    public static Rule parseDefaultRule(String encoded, boolean group, boolean official) {
        return parseDefaultRule(encoded, group, official, false);
    }

    public static Rule parseDefaultRule(String encoded, boolean group, boolean official, boolean legacyIgnoreWechatDnd) {
        Json reader = new Json(encoded, MAX_DEFAULT_JSON_BYTES);
        Rule fallback = defaultRule(group, official);
        Map<String, Object> object = reader.empty() ? Map.of() : reader.object(COMMON_FIELDS);
        reader.finish();
        return fromObject(object, fallback.id(), fallback.talker(), fallback.label(), group, official,
                false, true, legacyIgnoreWechatDnd);
    }

    public static String encodeDefaultRule(Rule rule, boolean group, boolean official) {
        if (rule == null) throw invalid("missing default rule");
        StringBuilder encoded = new StringBuilder();
        appendObject(encoded, rule, true, group, official);
        return checkedEncoding(encoded, MAX_DEFAULT_JSON_BYTES);
    }

    private static Rule fromObject(Map<String, Object> object, String id, String talker, String label,
                                   boolean group, boolean official, boolean enabled, boolean template,
                                   boolean legacyIgnoreWechatDnd) {
        boolean blockAtAll = bool(object, "blockAtAll", false);
        boolean blockAtMe = bool(object, "blockAtMe", false);
        return new Rule(id, talker, label, group, official, bool(object, "enabled", enabled),
                number(object, "mode", MODE_NOTIFY), bool(object, "vibrate", true), bool(object, "sound", true),
                bool(object, "markRead", true), bool(object, "quickReply", false), bool(object, "quoteQuickReply", false),
                bool(object, "mergeByTalker", false), bool(object, "showDetail", true),
                bool(object, "ignoreWechatDnd", legacyIgnoreWechatDnd), bool(object, "muteEnable", false),
                text(object, "muteStart", DEFAULT_MUTE_START), text(object, "muteEnd", DEFAULT_MUTE_END),
                text(object, "ringtone", ""), (!template || group) && blockAtAll,
                (!template || group) && blockAtMe,
                template ? "" : text(object, "onlyMembers", ""), template ? "" : text(object, "blockMembers", ""));
    }

    /** An exact disabled rule still overrides the template; only deletion restores inheritance. */
    public static Rule effectiveRule(List<Rule> rules, Rule privateRule, Rule groupRule, Rule officialRule, String talker) {
        String normalized = talker == null ? "" : trim(talker);
        if (normalized.isEmpty() || isSystemTalker(normalized)) return null;
        requireIdentity(normalized);
        if (rules == null || rules.size() > MAX_RULES) throw invalid("rule capacity");
        for (Rule rule : rules) {
            if (rule == null) throw invalid("missing rule");
            if (rule.talker().equals(normalized)) return rule;
        }
        boolean group = isGroupTalker(normalized);
        boolean official = isOfficialTalker(normalized);
        Rule template = group ? groupRule : official ? officialRule : privateRule;
        if (template == null) throw invalid("missing default rule");
        return new Rule(normalized, normalized, normalized, group, official, template.enabled(), template.mode(),
                template.vibrate(), template.sound(), template.markRead(), template.quickReply(), template.quoteQuickReply(),
                template.mergeByTalker(), template.showDetail(), template.ignoreWechatDnd(), template.muteEnable(),
                template.muteStart(), template.muteEnd(), template.ringtone(), template.blockAtAll(), template.blockAtMe(), "", "");
    }

    public static Rule effectiveRule(Map<String, ?> configuration, String talker) {
        if (configuration == null) throw invalid("missing configuration");
        return effectiveRule(parseRules(setting(configuration, RULES)),
                parseDefaultRule(setting(configuration, DEFAULT_PRIVATE), false, false),
                parseDefaultRule(setting(configuration, DEFAULT_GROUP), true, false),
                parseDefaultRule(setting(configuration, DEFAULT_OFFICIAL), false, true), talker);
    }

    public static Rule effectiveRule(FeatureContext context, String talker) {
        if (context == null) throw invalid("missing context");
        return effectiveRule(parseRules(context.setting(RULES)),
                parseDefaultRule(context.setting(DEFAULT_PRIVATE), false, false),
                parseDefaultRule(context.setting(DEFAULT_GROUP), true, false),
                parseDefaultRule(context.setting(DEFAULT_OFFICIAL), false, true), talker);
    }

    /** Only ringtone values can own attachments; labels, identities and member rules remain opaque text. */
    public static Set<String> ringtoneReferences(Map<String, ?> configuration) {
        if (configuration == null) throw invalid("missing configuration");
        LinkedHashSet<String> references = new LinkedHashSet<>();
        for (Rule rule : parseRules(setting(configuration, RULES))) addRingtoneReference(references, rule);
        addRingtoneReference(references, parseDefaultRule(setting(configuration, DEFAULT_PRIVATE), false, false));
        addRingtoneReference(references, parseDefaultRule(setting(configuration, DEFAULT_GROUP), true, false));
        addRingtoneReference(references, parseDefaultRule(setting(configuration, DEFAULT_OFFICIAL), false, true));
        return Collections.unmodifiableSet(references);
    }

    private static void addRingtoneReference(Set<String> references, Rule rule) {
        if (rule.ringtone().startsWith(MEDIA_PREFIX)) references.add(rule.ringtone());
    }

    private static String setting(Map<String, ?> values, SettingKey<String> key) {
        if (!values.containsKey(key.id())) return key.defaultValue();
        Object value = values.get(key.id());
        if (!(value instanceof String text)) throw invalid("setting type");
        return text;
    }

    public static boolean isGroupTalker(String talker) {
        return talker != null && (talker.endsWith("@chatroom") || talker.endsWith("@im.chatroom"));
    }

    public static boolean isOfficialTalker(String talker) {
        return talker != null && (talker.startsWith("gh_") || talker.endsWith("@app") || talker.equals("newsapp"));
    }

    public static boolean isSystemTalker(String talker) { return SYSTEM_TALKERS.contains(talker == null ? "" : trim(talker)); }

    public static String normalizeTime(String value, String fallback) {
        int seconds = parseTimeToSecond(value);
        if (seconds < 0) return fallback;
        return String.format(Locale.US, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    /** Preserves the source helper's optional seconds and malformed-seconds-to-zero fallback. */
    public static int parseTimeToSecond(String value) {
        if (value == null || trim(value).isEmpty()) return -1;
        String[] parts = trim(value).split(":", -1);
        if (parts.length < 2 || parts.length > 3) return -1;
        try {
            int hour = Integer.parseInt(parts[0]);
            int minute = Integer.parseInt(parts[1]);
            int second = 0;
            if (parts.length == 3) {
                try { second = Integer.parseInt(parts[2]); }
                catch (NumberFormatException invalid) { second = 0; }
            }
            if (hour < 0 || hour > 23 || minute < 0 || minute > 59 || second < 0 || second > 59) return -1;
            return hour * 3600 + minute * 60 + second;
        } catch (NumberFormatException invalid) { return -1; }
    }

    public static Set<String> splitMemberRules(String value) {
        if (value == null) return Set.of();
        requireText(value, MAX_MEMBER_CHARS);
        if (trim(value).isEmpty()) return Set.of();
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (String part : value.replace('，', ',').replace('；', ',').replace(';', ',').replace('\n', ',').split(",", -1)) {
            String member = trim(part);
            if (member.isEmpty()) continue;
            requireText(member, MAX_ID_CHARS);
            result.add(member);
            if (result.size() > MAX_MEMBERS) throw invalid("member capacity");
        }
        return Collections.unmodifiableSet(result);
    }

    public static String normalizeMemberRules(String value) { return String.join(",", splitMemberRules(value)); }

    public static boolean memberRuleMatches(String rule, String senderId, String senderName, String pureContent) {
        Set<String> rules = splitMemberRules(rule);
        if (rules.isEmpty()) return false;
        String id = lower(senderId);
        String name = lower(senderName);
        String content = lower(pureContent);
        for (String item : rules) {
            String key = item.toLowerCase(Locale.US);
            if (!id.isEmpty() && (id.contains(key) || key.contains(id))
                    || !name.isEmpty() && (name.contains(key) || key.contains(name))
                    || !content.isEmpty() && (content.startsWith(key + ":") || content.startsWith(key + "："))) return true;
        }
        return false;
    }

    private static String lower(String value) { return value == null ? "" : value.toLowerCase(Locale.US); }

    /** Kotlin's source trim/isBlank also recognize nonbreaking and ideographic spaces. */
    private static String trim(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && whitespace(value.charAt(start))) start++;
        while (end > start && whitespace(value.charAt(end - 1))) end--;
        return value.substring(start, end);
    }
    private static boolean whitespace(char character) {
        return Character.isWhitespace(character) || Character.isSpaceChar(character);
    }

    private static void requireIdentity(String value) {
        requireText(value, MAX_ID_CHARS);
        if (value.isEmpty() || !value.equals(trim(value))) throw invalid("identity");
        for (int index = 0; index < value.length(); index++) if (Character.isISOControl(value.charAt(index))) throw invalid("identity");
    }

    private static void requireText(String value, int maximum) {
        if (value == null || value.length() > maximum) throw invalid("text capacity");
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (character == 0) throw invalid("NUL");
            if (Character.isHighSurrogate(character)) {
                if (++index >= value.length() || !Character.isLowSurrogate(value.charAt(index))) throw invalid("UTF-16");
            } else if (Character.isLowSurrogate(character)) throw invalid("UTF-16");
        }
    }

    private static boolean bool(Map<String, Object> object, String key, boolean fallback) {
        if (!object.containsKey(key)) return fallback;
        if (!(object.get(key) instanceof Boolean value)) throw invalid("boolean field");
        return value;
    }
    private static int number(Map<String, Object> object, String key, int fallback) {
        if (!object.containsKey(key)) return fallback;
        if (!(object.get(key) instanceof Integer value)) throw invalid("integer field");
        return value;
    }
    private static String text(Map<String, Object> object, String key, String fallback) {
        if (!object.containsKey(key)) return fallback;
        if (!(object.get(key) instanceof String value)) throw invalid("string field");
        return value;
    }
    private static boolean validRules(String value) {
        try { parseRules(value); return true; }
        catch (IllegalArgumentException invalid) { return false; }
    }
    private static boolean validDefault(String value, boolean group, boolean official) {
        try { parseDefaultRule(value, group, official); return true; }
        catch (IllegalArgumentException invalid) { return false; }
    }
    private static IllegalArgumentException invalid(String reason) { return new IllegalArgumentException("Invalid notification " + reason); }

    private static String checkedEncoding(StringBuilder encoded, int maximum) {
        String result = encoded.toString();
        if (result.length() > maximum || result.getBytes(StandardCharsets.UTF_8).length > maximum) throw invalid("JSON capacity");
        return result;
    }

    private static void appendObject(StringBuilder out, Rule rule, boolean template, boolean group, boolean official) {
        out.append('{');
        if (!template) {
            field(out, "id", rule.id()); field(out, "talker", rule.talker()); field(out, "label", rule.label());
            field(out, "group", rule.group()); field(out, "official", rule.official());
        }
        field(out, "enabled", rule.enabled()); field(out, "mode", rule.mode()); field(out, "vibrate", rule.vibrate());
        field(out, "sound", rule.sound()); field(out, "markRead", rule.markRead()); field(out, "quickReply", rule.quickReply());
        field(out, "quoteQuickReply", rule.quoteQuickReply()); field(out, "mergeByTalker", rule.mergeByTalker());
        field(out, "showDetail", rule.showDetail()); field(out, "ignoreWechatDnd", rule.ignoreWechatDnd());
        field(out, "muteEnable", rule.muteEnable()); field(out, "muteStart", rule.muteStart()); field(out, "muteEnd", rule.muteEnd());
        field(out, "ringtone", rule.ringtone()); field(out, "blockAtAll", (!template || group && !official) && rule.blockAtAll());
        field(out, "blockAtMe", (!template || group && !official) && rule.blockAtMe());
        if (!template) { field(out, "onlyMembers", rule.onlyMembers()); field(out, "blockMembers", rule.blockMembers()); }
        out.append('}');
    }
    private static void field(StringBuilder out, String name, Object value) {
        if (out.charAt(out.length() - 1) != '{') out.append(',');
        quote(out, name); out.append(':');
        if (value instanceof String text) quote(out, text); else out.append(value);
    }
    private static void quote(StringBuilder out, String value) {
        out.append('"');
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (character < 0x20) {
                        out.append("\\u00");
                        out.append(Character.forDigit(character >>> 4, 16));
                        out.append(Character.forDigit(character & 15, 16));
                    } else out.append(character);
                }
            }
        }
        out.append('"');
    }

    /** This schema contains only arrays of scalar-valued objects: nested inputs never recurse. */
    private static final class Json {
        private final String encoded;
        private int position;
        Json(String encoded, int maximum) {
            if (encoded == null || encoded.length() > maximum || encoded.getBytes(StandardCharsets.UTF_8).length > maximum)
                throw invalid("JSON capacity");
            this.encoded = encoded;
        }
        boolean empty() { white(); return position == encoded.length(); }
        void finish() { if (!empty()) throw invalid("trailing JSON"); }
        private void white() {
            while (position < encoded.length() && " \n\r\t".indexOf(encoded.charAt(position)) >= 0) position++;
        }
        boolean take(char character) {
            white();
            if (position >= encoded.length() || encoded.charAt(position) != character) return false;
            position++;
            return true;
        }
        void expect(char character) { if (!take(character)) throw invalid("JSON syntax"); }
        Map<String, Object> object(Set<String> allowed) {
            expect('{');
            Map<String, Object> result = new LinkedHashMap<>();
            if (take('}')) return result;
            do {
                String key = string();
                if (!allowed.contains(key) || result.containsKey(key)) throw invalid("unknown or duplicate JSON field");
                expect(':');
                white();
                if (position >= encoded.length()) throw invalid("JSON value");
                Object value;
                char first = encoded.charAt(position);
                if (first == '"') value = string();
                else if (encoded.startsWith("true", position)) { position += 4; value = true; }
                else if (encoded.startsWith("false", position)) { position += 5; value = false; }
                else value = integer();
                result.put(key, value);
            } while (take(','));
            expect('}');
            return result;
        }
        private int integer() {
            int start = position;
            if (position < encoded.length() && encoded.charAt(position) == '-') position++;
            int digits = position;
            while (position < encoded.length() && encoded.charAt(position) >= '0' && encoded.charAt(position) <= '9') position++;
            if (position == digits || position - digits > 1 && encoded.charAt(digits) == '0') throw invalid("JSON integer");
            try { return Integer.parseInt(encoded.substring(start, position)); }
            catch (NumberFormatException invalid) { throw invalid("JSON integer"); }
        }
        private String string() {
            expect('"');
            StringBuilder result = new StringBuilder();
            while (position < encoded.length()) {
                char character = encoded.charAt(position++);
                if (character == '"') return result.toString();
                if (character < 0x20) throw invalid("JSON control character");
                if (character == '\\') {
                    if (position >= encoded.length()) throw invalid("JSON escape");
                    character = encoded.charAt(position++);
                    switch (character) {
                        case '"', '\\', '/' -> result.append(character);
                        case 'b' -> result.append('\b'); case 'f' -> result.append('\f');
                        case 'n' -> result.append('\n'); case 'r' -> result.append('\r'); case 't' -> result.append('\t');
                        case 'u' -> {
                            if (position + 4 > encoded.length()) throw invalid("JSON escape");
                            int code = 0;
                            for (int count = 0; count < 4; count++) {
                                char hexadecimal = encoded.charAt(position++);
                                int digit = hexadecimal <= 0x7f ? Character.digit(hexadecimal, 16) : -1;
                                if (digit < 0) throw invalid("JSON escape");
                                code = code * 16 + digit;
                            }
                            result.append((char) code);
                        }
                        default -> throw invalid("JSON escape");
                    }
                } else result.append(character);
                if (result.length() > MAX_MEMBER_CHARS) throw invalid("JSON string capacity");
            }
            throw invalid("unterminated JSON string");
        }
    }
}
