package com.nice.mm.core.grouprename;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Versioned Nice storage adaptation of source templates, bindings and dynamic room keys. */
public final class GroupRenameConfig {
    public static final int MAX_TEXT = 32768;
    public static final int MAX_ENCODED = 256 * 1024;
    public static final int MAX_GROUPS = 512;
    public static final int MAX_TEMPLATES = 256;
    public record Template(String id, String name, boolean enabled, int delaySeconds,
                           String promptType, String bothOrder, String text, String cardTitle, String cardDesc) {
        public Template {
            require(id != null && !id.isBlank() && id.length() <= 256);
            require(name != null && name.length() <= 512);
            require(delaySeconds >= 0 && delaySeconds <= 600);
            require(promptType != null && List.of("text", "card", "both").contains(promptType));
            require(bothOrder != null && List.of("text_first", "card_first").contains(bothOrder));
            checkText(text); checkText(cardTitle); checkText(cardDesc);
        }
    }
    /** null content means inherit, whereas an empty string deliberately overrides with empty. */
    public record Rule(String groupId, String label, String templateId, String promptType,
                       String bothOrder, String text, String cardTitle, String cardDesc) {
        public Rule {
            require(isGroup(groupId));
            require(label != null && label.length() <= 512);
            require(templateId != null && templateId.length() <= 256);
            require(promptType != null && List.of("global", "text", "card", "both").contains(promptType));
            require(bothOrder != null && List.of("text_first", "card_first").contains(bothOrder));
            if (text != null) checkText(text);
            if (cardTitle != null) checkText(cardTitle);
            if (cardDesc != null) checkText(cardDesc);
        }
    }
    /** Immutable source-precedence result; null group content inherits, empty deliberately overrides. */
    public record Delivery(boolean enabled, int delaySeconds, String promptType, String bothOrder,
                           String text, String cardTitle, String cardDesc) { }
    public static Delivery resolve(Delivery global, Rule group, Template template) {
        if (template != null) return new Delivery(template.enabled(), template.delaySeconds(), template.promptType(),
                template.bothOrder(), template.text(), template.cardTitle(), template.cardDesc());
        boolean inheritType = group == null || group.promptType().equals("global");
        return new Delivery(true, global.delaySeconds(), inheritType ? global.promptType() : group.promptType(),
                inheritType ? global.bothOrder() : group.bothOrder(),
                group == null || group.text() == null ? global.text() : group.text(),
                group == null || group.cardTitle() == null ? global.cardTitle() : group.cardTitle(),
                group == null || group.cardDesc() == null ? global.cardDesc() : group.cardDesc());
    }
    private GroupRenameConfig() { }
    public static boolean isGroup(String value) {
        return value != null && !value.isBlank() && value.length() <= 512
                && (value.endsWith("@chatroom") || value.endsWith("@im.chatroom"));
    }
    public static Set<String> groups(String value) {
        require(value != null && value.length() <= MAX_ENCODED);
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (String token : value.split("[|,]", -1)) {
            String id = token.strip();
            if (id.isEmpty()) continue;
            require(isGroup(id));
            result.add(id);
            require(result.size() <= MAX_GROUPS);
        }
        return java.util.Collections.unmodifiableSet(result);
    }
    public static boolean validGroups(String value) {
        try { groups(value); return true; } catch (IllegalArgumentException failure) { return false; }
    }
    public static boolean validTemplates(String value) {
        try { templates(value); return true; } catch (IllegalArgumentException failure) { return false; }
    }
    public static boolean validRules(String value) {
        try { rules(value); return true; } catch (IllegalArgumentException failure) { return false; }
    }
    public static List<Template> templates(String value) {
        List<Template> result = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (String[] fields : records(value, 9, MAX_TEMPLATES)) {
            require("true".equals(fields[2]) || "false".equals(fields[2]));
            Template item = new Template(fields[0], fields[1], Boolean.parseBoolean(fields[2]),
                    parseDelay(fields[3]), fields[4], fields[5], fields[6], fields[7], fields[8]);
            require(ids.add(item.id())); result.add(item);
        }
        return List.copyOf(result);
    }
    public static List<Rule> rules(String value) {
        List<Rule> result = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (String[] f : records(value, 8, MAX_GROUPS)) {
            Rule item = new Rule(f[0], f[1], f[2], f[3], f[4], f[5], f[6], f[7]);
            require(ids.add(item.groupId())); result.add(item);
        }
        return List.copyOf(result);
    }
    public static String encodeTemplates(List<Template> values) {
        require(values.size() <= MAX_TEMPLATES);
        List<String[]> rows = new ArrayList<>();
        for (Template t : values) rows.add(new String[]{t.id(), t.name(), Boolean.toString(t.enabled()),
                Integer.toString(t.delaySeconds()), t.promptType(), t.bothOrder(), t.text(), t.cardTitle(), t.cardDesc()});
        String encoded = encode(rows);
        templates(encoded); return encoded;
    }
    public static String encodeRules(List<Rule> values) {
        require(values.size() <= MAX_GROUPS);
        List<String[]> rows = new ArrayList<>();
        for (Rule r : values) rows.add(new String[]{r.groupId(), r.label(), r.templateId(), r.promptType(),
                r.bothOrder(), r.text(), r.cardTitle(), r.cardDesc()});
        String encoded = encode(rows);
        rules(encoded); return encoded;
    }
    private static List<String[]> records(String value, int fields, int maximum) {
        require(value != null && value.length() <= MAX_ENCODED);
        if (value.isEmpty()) return List.of();
        require(value.startsWith("v1\n"));
        String[] lines = value.substring(3).split("\n", -1);
        require(lines.length <= maximum);
        List<String[]> result = new ArrayList<>();
        for (String line : lines) {
            String[] tokens = line.split("\t", -1);
            require(tokens.length == fields);
            for (int i = 0; i < tokens.length; i++) tokens[i] = decode(tokens[i]);
            result.add(tokens);
        }
        return result;
    }
    private static String decode(String value) {
        if (value.equals("~")) return null;
        try {
            byte[] bytes = Base64.getDecoder().decode(value);
            require(bytes.length <= MAX_TEXT * 4);
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException failure) { throw new IllegalArgumentException("Rename UTF-8", failure); }
    }
    private static String encode(List<String[]> rows) {
        if (rows.isEmpty()) return "";
        StringBuilder result = new StringBuilder("v1\n");
        for (String[] row : rows) {
            if (result.length() > 3) result.append('\n');
            for (int i = 0; i < row.length; i++) {
                if (i > 0) result.append('\t');
                result.append(row[i] == null ? "~" : Base64.getEncoder().encodeToString(row[i].getBytes(StandardCharsets.UTF_8)));
                require(result.length() <= MAX_ENCODED);
            }
        }
        return result.toString();
    }
    private static int parseDelay(String value) { require(value != null); return Integer.parseInt(value); }
    private static void checkText(String value) { require(value != null && value.length() <= MAX_TEXT); }
    private static void require(boolean condition) {
        if (!condition) throw new IllegalArgumentException("Rename configuration capacity or format");
    }
}
