package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Portable source toolbar settings; JSON is validated before persistence or backup restore. */
public final class ChatToolbarSettings {
    public static final String ID = "chat_toolbar";
    public static final String TITLE = "聊天工具栏";
    public static final String ROUTE = "chat-toolbar";
    public static final String DISPLAY_BOTH = "both";
    public static final String DISPLAY_ICON = "icon";
    public static final String DISPLAY_TEXT = "text";
    public static final String QUICK_REPLY_ID = "quick_reply";
    public static final String SYSTEM_CAMERA_ID = "system_camera";

    /** Sixteen IDs/flags need under 1 KiB canonically; allow whitespace and reordered input. */
    public static final int MAX_ITEMS_JSON_BYTES = 4 * 1024;
    /** One half of the independent 1 MiB ConfigCodec envelope; full configurations may still refuse. */
    public static final int MAX_QUICK_REPLIES_JSON_BYTES = 512 * 1024;
    public static final int MAX_QUICK_REPLIES = 256;
    /** Matches Nice's native text sender boundary; measured in UTF-16 code units. */
    public static final int MAX_REPLY_CHARS = 32768;
    /** Bounded toolbar state and deferred restoration debt retained until cleanup completes. */
    public static final long STATE_BYTES = 8L * 1024 * 1024;

    public record Tool(String id, String title, Set<String> resourceNames, Set<String> hostTitles) {
        public Tool {
            Objects.requireNonNull(id);
            Objects.requireNonNull(title);
            resourceNames = Set.copyOf(resourceNames);
            hostTitles = Set.copyOf(hostTitles);
        }
    }
    public record Item(String id, boolean enabled) {
        public Item { Objects.requireNonNull(id); }
    }

    private static Tool tool(String id, String title, String... resources) {
        return new Tool(id, title, Set.of(resources), Set.of(title));
    }
    private static final List<Tool> TOOLS = List.of(
            tool(QUICK_REPLY_ID, "快捷回复"),
            tool("album", "相册", "panel_icon_pic"),
            tool(SYSTEM_CAMERA_ID, "系统拍摄"),
            tool("camera", "拍摄", "panel_icon_camera"),
            tool("video_call", "视频通话", "panel_icon_voip"),
            new Tool("voice_call", "语音通话", Set.of("panel_icon_multitalk", "panel_icon_voipvoice"),
                    Set.of("语音通话", "多人通话")),
            tool("location", "位置", "panel_icon_location"),
            tool("red_packet", "红包", "panel_icon_luckymoney"),
            tool("gift", "礼物", "icons_filled_gift_chatting"),
            tool("transfer", "转账", "panel_icon_transfer"),
            tool("voice_input", "语音输入", "panel_icon_voiceinput"),
            tool("favorite", "收藏", "panel_icon_fav"),
            tool("solitaire", "接龙", "icons_outlined_continued_form"),
            tool("contact_card", "个人名片", "panel_icon_friendcard"),
            tool("file", "文件", "panel_icon_file_explorer"),
            tool("music", "音乐", "icon_music_filled"));
    private static final List<Item> DEFAULT_ITEMS = TOOLS.stream()
            .map(tool -> new Item(tool.id(), !QUICK_REPLY_ID.equals(tool.id()))).toList();

    public static final SettingKey<Boolean> ENABLED = key("enabled", Boolean.class, false, value -> true);
    public static final SettingKey<String> DISPLAY_MODE = key("display_mode", String.class, DISPLAY_BOTH,
            value -> DISPLAY_BOTH.equals(value) || DISPLAY_ICON.equals(value) || DISPLAY_TEXT.equals(value));
    public static final SettingKey<String> ITEMS = key("items", String.class, "[]", ChatToolbarSettings::validItems);
    public static final SettingKey<String> QUICK_REPLIES = key("quick_replies", String.class, "[]",
            ChatToolbarSettings::validQuickReplies);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, DISPLAY_MODE, ITEMS, QUICK_REPLIES);

    private ChatToolbarSettings() { }
    private static <T> SettingKey<T> key(String suffix, Class<T> type, T value,
                                         java.util.function.Predicate<T> validator) {
        return new SettingKey<>(ID + "." + suffix, ID, type, value, 1, BackupPolicy.INCLUDE, validator);
    }
    public static List<Tool> tools() { return TOOLS; }
    public static Tool tool(String id) {
        for (Tool tool : TOOLS) if (tool.id().equals(id)) return tool;
        return null;
    }
    public static Tool toolForResourceName(String name) {
        if (name != null) for (Tool tool : TOOLS) if (tool.resourceNames().contains(name)) return tool;
        return null;
    }
    public static Tool toolForHostTitle(String title) {
        if (title != null) for (Tool tool : TOOLS) if (tool.hostTitles().contains(trim(title))) return tool;
        return null;
    }
    public static List<Item> defaultItems() { return DEFAULT_ITEMS; }

    /** First duplicate wins, unknown IDs are ignored, and missing source tools append in default order. */
    public static List<Item> parseItems(String encoded) {
        Json json = new Json(encoded, MAX_ITEMS_JSON_BYTES);
        if (json.blank()) return DEFAULT_ITEMS;
        Map<String, Item> result = new LinkedHashMap<>();
        json.expect('[');
        if (!json.take(']')) {
            do {
                Map<String, Object> object = json.object();
                Object rawId = object.getOrDefault("id", "");
                Object rawEnabled = object.getOrDefault("enabled", Boolean.TRUE);
                if (!(rawId instanceof String id) || !(rawEnabled instanceof Boolean enabled))
                    throw invalid("item type");
                id = trim(id);
                if (tool(id) != null) result.putIfAbsent(id, new Item(id, enabled));
            } while (json.take(','));
            json.expect(']');
        }
        json.finish();
        appendDefaults(result);
        return List.copyOf(result.values());
    }
    public static List<Item> loadItems(String encoded) { return parseItems(encoded); }

    public static String encodeItems(List<Item> items) {
        Objects.requireNonNull(items);
        Map<String, Item> normalized = new LinkedHashMap<>();
        for (Item item : items) {
            Objects.requireNonNull(item);
            if (tool(item.id()) != null) normalized.putIfAbsent(item.id(), item);
        }
        appendDefaults(normalized);
        StringBuilder out = new StringBuilder("[");
        for (Item item : normalized.values()) {
            if (out.length() > 1) out.append(',');
            out.append("{\"id\":"); quote(out, item.id());
            out.append(",\"enabled\":").append(item.enabled()).append('}');
        }
        return checked(out.append(']').toString(), MAX_ITEMS_JSON_BYTES);
    }
    public static String saveItems(List<Item> items) { return encodeItems(items); }
    private static void appendDefaults(Map<String, Item> items) {
        for (Item item : DEFAULT_ITEMS) items.putIfAbsent(item.id(), item);
    }

    /** Source reading keeps duplicate replies; saving trims, removes blanks and deduplicates in order. */
    public static List<String> parseQuickReplies(String encoded) {
        Json json = new Json(encoded, MAX_QUICK_REPLIES_JSON_BYTES);
        if (json.blank()) return List.of();
        List<String> result = new ArrayList<>();
        json.expect('[');
        if (!json.take(']')) {
            do {
                String reply = reply(json.string());
                if (!reply.isEmpty()) {
                    if (result.size() >= MAX_QUICK_REPLIES) throw invalid("reply count");
                    result.add(reply);
                }
            } while (json.take(','));
            json.expect(']');
        }
        json.finish();
        return List.copyOf(result);
    }
    public static List<String> loadQuickReplies(String encoded) { return parseQuickReplies(encoded); }
    public static String encodeQuickReplies(List<String> replies) {
        Objects.requireNonNull(replies);
        Set<String> normalized = new LinkedHashSet<>();
        for (String value : replies) {
            String reply = reply(Objects.requireNonNull(value));
            if (!reply.isEmpty()) {
                normalized.add(reply);
                if (normalized.size() > MAX_QUICK_REPLIES) throw invalid("reply count");
            }
        }
        StringBuilder out = new StringBuilder("[");
        for (String reply : normalized) {
            if (out.length() > 1) out.append(',');
            quote(out, reply);
            if (out.length() > MAX_QUICK_REPLIES_JSON_BYTES) throw invalid("JSON capacity");
        }
        return checked(out.append(']').toString(), MAX_QUICK_REPLIES_JSON_BYTES);
    }
    public static String saveQuickReplies(List<String> replies) { return encodeQuickReplies(replies); }
    private static String reply(String value) {
        String result = trim(value);
        if (result.length() > MAX_REPLY_CHARS) throw invalid("reply length");
        return result;
    }
    /** Preserve Kotlin trim/isBlank semantics, including nonbreaking and ideographic spaces. */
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
    private static boolean validItems(String value) {
        try { parseItems(value); return true; }
        catch (IllegalArgumentException failure) { return false; }
    }
    private static boolean validQuickReplies(String value) {
        try { parseQuickReplies(value); return true; }
        catch (IllegalArgumentException failure) { return false; }
    }
    private static IllegalArgumentException invalid(String reason) {
        return new IllegalArgumentException("Invalid chat toolbar " + reason);
    }
    private static String checked(String value, int maximum) {
        if (value == null || value.length() > maximum || value.getBytes(StandardCharsets.UTF_8).length > maximum)
            throw invalid("JSON capacity");
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (Character.isHighSurrogate(character)) {
                if (++index >= value.length() || !Character.isLowSurrogate(value.charAt(index))) throw invalid("UTF-16");
            } else if (Character.isLowSurrogate(character)) throw invalid("UTF-16");
        }
        return value;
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
                        out.append("\\u00").append(Character.forDigit(character >>> 4, 16))
                                .append(Character.forDigit(character & 15, 16));
                    } else out.append(character);
                }
            }
        }
        out.append('"');
    }

    /** Same scalar-token parser style as CustomNotificationSettings; no Android or recursive input. */
    private static final class Json {
        private final String encoded;
        private int position;
        Json(String encoded, int maximum) { this.encoded = checked(encoded, maximum); }
        boolean blank() { return trim(encoded).isEmpty(); }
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
        Map<String, Object> object() {
            expect('{');
            Map<String, Object> result = new LinkedHashMap<>();
            if (take('}')) return result;
            do {
                String key = string();
                if (!Set.of("id", "enabled").contains(key) || result.containsKey(key)) throw invalid("item field");
                expect(':'); white();
                Object value;
                if (position < encoded.length() && encoded.charAt(position) == '"') value = string();
                else if (encoded.startsWith("true", position)) { position += 4; value = true; }
                else if (encoded.startsWith("false", position)) { position += 5; value = false; }
                else throw invalid("item value");
                result.put(key, value);
            } while (take(','));
            expect('}');
            return result;
        }
        String string() {
            expect('"');
            StringBuilder result = new StringBuilder();
            while (position < encoded.length()) {
                char character = encoded.charAt(position++);
                if (character == '"') return checked(result.toString(), MAX_QUICK_REPLIES_JSON_BYTES);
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
            }
            throw invalid("unterminated JSON string");
        }
    }
}
