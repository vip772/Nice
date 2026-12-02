package com.nice.mm.runtime.host;

import android.text.Html;
import com.nice.mm.runtime.config.GroupLeaveFavoritesProtocol;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Selective 3180 wire decode. Never constructs m3 or the repeated native favorite graph. */
final class HostGroupLeaveFavoriteMetadata {
    private static final Pattern XML_VALUE = Pattern.compile(
            "<(desc|content|title|pagetitle|datatitle|pagedesc|datadesc|label|poiname|locationname|songname|filename|sourcedisplayname|sourcename|appname|description)(?:\\s[^>]*)?>(.*?)</\\1>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern TAG_LIST = Pattern.compile("<taglist(?:\\s[^>]*)?>(.*?)</taglist>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern TAG = Pattern.compile("<tag(?:\\s[^>]*)?>(.*?)</tag>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern IDENTITY = Pattern.compile("(?<![A-Za-z0-9_-])(?:wxid_[A-Za-z0-9_-]+|gh_[A-Za-z0-9_-]+|[A-Za-z0-9_-]+@(?:im\\.)?chatroom)");
    private static final Set<String> EXTENSIONS = Set.of("silk", "amr", "mp3", "mp4", "jpg", "jpeg", "png", "gif", "htm", "html");

    interface TagLookup { String name(int id) throws Exception; }
    record Metadata(String title, String summary, ArrayList<String> tags, boolean matches) { }
    static final class Capacity extends IllegalStateException {
        Capacity(String message) { super(message); }
    }

    static Metadata read(int type, String xml, byte[] favorite, byte[] tagProto, String from,
                         String rawSources, HostDirectory directory, TagLookup lookup, String search) throws Exception {
        Sources sources = new Sources();
        sources.observe(rawSources);
        sources.observe(xml);
        NativeFields fields = new NativeFields(favorite, sources);
        Map<String, String> values = xmlValues(xml);
        String xmlTitle = xmlTitle(values, type);
        String nativeTitle = fields.title(type, from);
        String title = type == 5 || type == 8 || type == 19 ? first(xmlTitle, nativeTitle) : first(nativeTitle, xmlTitle);
        if (title.isBlank() && type == 1) title = fields.longestContent;
        if (title.isBlank()) {
            for (String value : values.values()) if (userContent(value)) { title = value; break; }
        }
        if (title.isBlank()) title = fields.fallback();
        String label = typeLabel(type);
        if (title.isBlank()) title = label + "收藏";
        String summary = sources.summary(type, fields.durationMillis, directory);
        LinkedHashSet<String> fullTags = tags(tagProto, xml, lookup);
        boolean matches = search.isEmpty() || contains(title, search) || contains(summary, search);
        ArrayList<String> renderedTags = new ArrayList<>(fullTags.size());
        for (String tag : fullTags) {
            matches |= contains(tag, search);
            renderedTags.add(bounded(tag, GroupLeaveFavoritesProtocol.MAX_TAG_CHARS));
        }
        // Search observes complete selected fields. These are the only display truncations.
        return new Metadata(bounded(title, GroupLeaveFavoritesProtocol.MAX_TITLE_CHARS),
                bounded(summary, GroupLeaveFavoritesProtocol.MAX_SNIPPET_CHARS), renderedTags, matches);
    }

    private static boolean contains(String value, String search) { return value.toLowerCase(Locale.US).contains(search); }

    private static LinkedHashSet<String> tags(byte[] bytes, String xml, TagLookup lookup) throws Exception {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        Wire ids = new Wire(bytes);
        while (ids.next()) {
            if (ids.field == 3 && ids.wire == 0) addTagId(result, ids.number, lookup);
            else if (ids.field == 3 && ids.wire == 2) {
                Wire packed = ids.child();
                while (packed.position < packed.end) addTagId(result, packed.varint(), lookup);
            }
        }
        Wire names = new Wire(bytes);
        boolean userDefined = false;
        while (names.next()) if (names.field == 2 && names.wire == 2) { userDefined = true; addTag(result, names.text()); }
        if (result.isEmpty() && !userDefined) {
            var sections = TAG_LIST.matcher(xml);
            while (sections.find()) {
                var entries = TAG.matcher(sections.group(1));
                while (entries.find()) addTag(result, entries.group(1));
            }
        }
        return result;
    }

    private static void addTagId(LinkedHashSet<String> tags, long value, TagLookup lookup) throws Exception {
        if (value > 0 && value <= Integer.MAX_VALUE && tags.size() < GroupLeaveFavoritesProtocol.MAX_TAGS)
            addTag(tags, lookup.name((int) value));
    }
    private static void addTag(LinkedHashSet<String> tags, String raw) {
        if (tags.size() >= GroupLeaveFavoritesProtocol.MAX_TAGS || raw == null) return;
        String value = displayText(raw);
        if (readableLabel(value)) tags.add(value);
    }

    private static final class Sources {
        String room = "", user = "";
        void observe(String value) {
            var matches = IDENTITY.matcher(value);
            while ((room.isEmpty() || user.isEmpty()) && matches.find()) {
                String id = matches.group();
                if (id.length() > GroupLeaveFavoritesProtocol.MAX_ACCOUNT_CHARS) throw new Capacity("收藏来源标识超过读取额度，已保留选择。");
                if (id.endsWith("@chatroom") || id.endsWith("@im.chatroom")) { if (room.isEmpty()) room = id; }
                else if (user.isEmpty()) user = id;
            }
        }
        String summary(int type, long duration, HostDirectory directory) {
            ArrayList<String> parts = new ArrayList<>();
            parts.add(typeLabel(type));
            if (type == 3 && duration > 0) parts.add(duration(duration));
            if (!room.isEmpty()) parts.add(named(room, name(directory, room)));
            if (!user.isEmpty()) {
                LinkedHashSet<String> names = new LinkedHashSet<>();
                String contact = name(directory, user);
                if (!contact.isEmpty() && !contact.equals(user)) names.add(contact);
                if (!room.isEmpty()) {
                    try {
                        String member = displayText(directory.memberDisplayName(room, user));
                        if (readableLabel(member) && !member.equals(user)) names.add(member);
                    } catch (Exception unavailable) { /* Source keeps the raw identity when optional names are unavailable. */ }
                }
                parts.add(named(user, String.join(" / ", names)));
            }
            return String.join(" · ", new LinkedHashSet<>(parts));
        }
        private static String name(HostDirectory directory, String id) {
            try {
                String name = displayText(directory.displayName(id));
                return readableLabel(name) ? name : "";
            } catch (Exception unavailable) { return ""; }
        }
        private static String named(String id, String name) { return name.isEmpty() || name.equals(id) ? id : name + "（" + id + "）"; }
    }

    private static String duration(long milliseconds) {
        long seconds = Math.max(1, (milliseconds + 999) / 1000), minutes = seconds / 60;
        return minutes == 0 ? seconds + "秒" : minutes + "分" + (seconds % 60 == 0 ? "钟" : seconds % 60 + "秒");
    }

    private static final class NativeFields {
        final String[] root = new String[24];
        final Map<Integer, String[]> messages = new LinkedHashMap<>();
        String longestContent = "";
        long durationMillis;
        NativeFields(byte[] bytes, Sources sources) {
            Wire data = new Wire(bytes);
            boolean firstData = true;
            while (data.next()) {
                if (data.wire != 2) continue;
                if (data.field == 5 || data.field == 6 || data.field == 7 || data.field == 20) {
                    String text = displayText(data.text());
                    root[data.field] = text;
                    observe(text, sources);
                } else if (data.field == 1 || data.field == 2 || data.field == 3 || data.field == 4
                        || data.field == 10 || data.field == 12 || data.field == 17 || data.field == 18) {
                    if (data.field == 2 && !firstData) continue;
                    String[] selected = new String[32];
                    Wire nested = data.child();
                    while (nested.next()) {
                        if (data.field == 2 && firstData && nested.field == 10 && nested.wire == 0)
                            durationMillis = Math.max(0, (int) nested.number);
                        if (nested.wire != 2 || !stringField(data.field, nested.field)) continue;
                        String text = displayText(nested.text());
                        sources.observe(text);
                        if (data.field != 2 && userContent(text) && text.length() > longestContent.length()) longestContent = text;
                        if (nested.field < selected.length) selected[nested.field] = text;
                    }
                    if (data.field != 2 || firstData) messages.put(data.field, selected);
                    if (data.field == 2) firstData = false;
                }
                // Other fields and nested/repeated graph bodies are skipped as slices.
            }
        }
        private void observe(String text, Sources sources) {
            sources.observe(text);
            if (userContent(text) && text.length() > longestContent.length()) longestContent = text;
        }
        private static boolean stringField(int parent, int field) {
            return switch (parent) {
                case 1 -> field >= 2 && field <= 12 && field != 6; // yr0 source
                case 2 -> field >= 1 && field <= 4 || field == 7 || field == 8 || field >= 11 && field <= 14 || field >= 16 && field <= 18 || field >= 20 && field <= 24;
                case 3 -> field >= 4 && field <= 8 || field == 12 || field == 13; // ar0 location
                case 4 -> field >= 1 && field <= 4 || field == 7 || field == 8 || field == 11; // ks0 web
                case 10 -> field >= 1 && field <= 4; // lr0 product
                case 12 -> field >= 1 && field <= 4; // ds0 card
                case 17 -> field >= 1 && field <= 5 || field == 9 || field >= 11 && field <= 13 || field >= 15 && field <= 18 || field == 20 || field >= 22 && field <= 25 || field == 28; // b03 named fields
                case 18 -> field == 1 || field == 3 || field == 4 || field == 6 || field == 7 || field >= 9 && field <= 11; // zq0 app
                default -> false;
            };
        }
        String title(int type, String from) {
            String data = nested(2, 1, 2);
            return switch (type) {
                case 1 -> value(root, 7);
                case 5 -> nested(4, 1);
                case 6 -> first(value(root, 5), nested(3, 5, 4));
                case 7, 16, 21, 32, 33, 17, 18 -> data;
                case 8, 19 -> first(value(root, 6), data);
                case 10, 11 -> nested(10, 1, 2);
                case 12, 15 -> nested(12, 1);
                case 14 -> first(displayText(from), value(root, 6), data);
                case 20 -> nested(17, 5, 3); // 3180 b03: desc, nickname; no legacy v/f fields.
                case 24 -> nested(18, 6, 4); // 3180 zq0: i/g; no legacy j field.
                default -> data;
            };
        }
        private String nested(int field, int... candidates) {
            String[] message = messages.get(field);
            if (message != null) for (int candidate : candidates) {
                String text = value(message, candidate);
                if (!text.isBlank()) return text;
            }
            return "";
        }
        String fallback() {
            String[] data = messages.get(2);
            if (data != null) for (String value : data) if (value != null && userContent(value)) return value;
            for (String value : root) if (value != null && userContent(value)) return value;
            for (String[] message : messages.values()) for (String value : message)
                if (value != null && userContent(value)) return value;
            return "";
        }
        private static String value(String[] fields, int index) { return fields[index] == null ? "" : fields[index]; }
    }

    /** A slice reader; length-delimited unknowns never allocate a copy or a native object. */
    private static final class Wire {
        final byte[] bytes;
        final int end;
        int position, field, wire, start, length;
        long number;
        Wire(byte[] bytes) { this(bytes, 0, bytes.length); }
        Wire(byte[] bytes, int start, int end) { this.bytes = bytes; position = start; this.end = end; }
        boolean next() {
            if (position == end) return false;
            long tag = varint();
            if (tag <= 0 || tag > Integer.MAX_VALUE) throw malformed();
            field = (int) (tag >>> 3); wire = (int) (tag & 7);
            if (field == 0) throw malformed();
            switch (wire) {
                case 0 -> number = varint();
                case 1 -> advance(8);
                case 2 -> {
                    long size = varint();
                    if (size < 0 || size > end - position) throw malformed();
                    start = position; length = (int) size; advance(length);
                }
                case 5 -> advance(4);
                default -> throw malformed();
            }
            return true;
        }
        long varint() {
            long value = 0;
            for (int shift = 0; shift < 64; shift += 7) {
                if (position == end) throw malformed();
                int b = bytes[position++] & 255;
                if (shift == 63 && (b & 254) != 0) throw malformed();
                value |= (long) (b & 127) << shift;
                if ((b & 128) == 0) return value;
            }
            throw malformed();
        }
        void advance(int count) { if (count > end - position) throw malformed(); position += count; }
        Wire child() { return new Wire(bytes, start, start + length); }
        String text() {
            try {
                return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes, start, length)).toString();
            } catch (CharacterCodingException invalid) { throw malformed(); }
        }
        private static IllegalArgumentException malformed() { return new IllegalArgumentException("Invalid favorite metadata wire"); }
    }

    private static Map<String, String> xmlValues(String xml) {
        Map<String, String> values = new LinkedHashMap<>();
        var matches = XML_VALUE.matcher(xml);
        while (matches.find()) {
            String value = displayText(matches.group(2));
            if (!value.isBlank()) values.putIfAbsent(matches.group(1).toLowerCase(Locale.US), value);
        }
        return values;
    }
    private static String xmlTitle(Map<String, String> values, int type) {
        String[] keys = switch (type) {
            case 1 -> new String[] {"desc", "content", "title"};
            case 5 -> new String[] {"pagetitle", "datatitle", "title", "pagedesc", "datadesc"};
            case 6 -> new String[] {"label", "poiname", "locationname", "title", "desc"};
            case 7 -> new String[] {"datatitle", "songname", "title", "datadesc", "desc"};
            case 8 -> new String[] {"datatitle", "filename", "title", "datadesc", "desc"};
            case 19 -> new String[] {"datatitle", "title", "sourcedisplayname", "appname", "desc"};
            default -> new String[] {"title", "desc", "datatitle", "description", "content", "filename"};
        };
        for (String key : keys) { String value = values.get(key); if (value != null && !value.isBlank()) return value; }
        return "";
    }
    private static String first(String... values) { for (String value : values) if (!value.isBlank()) return value; return ""; }
    private static boolean readableLabel(String value) { return !value.isBlank() && value.codePoints().anyMatch(Character::isLetterOrDigit); }
    private static boolean userContent(String value) {
        String lower = value.toLowerCase(Locale.US);
        return value.length() >= 2 && !EXTENSIONS.contains(lower) && !lower.startsWith("wxid_")
                && !lower.endsWith("@chatroom") && !lower.startsWith("content://") && !value.startsWith("/")
                && !value.startsWith(".") && !value.matches("^[A-Za-z]:[\\\\/].*")
                && !value.replace(" ", "").matches("(?i)[0-9a-f]{16,}") && !value.matches("[A-Za-z0-9_-]{24,}");
    }
    private static String displayText(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String value = raw.strip();
        if (value.startsWith("<![CDATA[") && value.endsWith("]]>")) value = value.substring(9, value.length() - 3);
        return bounded(Html.fromHtml(value, Html.FROM_HTML_MODE_LEGACY).toString(), Integer.MAX_VALUE);
    }
    static String bounded(String text, int limit) {
        StringBuilder result = new StringBuilder(Math.min(text.length(), limit));
        boolean space = false;
        for (int index = 0; index < text.length() && result.length() < limit; index++) {
            char value = text.charAt(index);
            if (Character.isWhitespace(value) || Character.isSpaceChar(value) || value == '\uFFFC') { if (!result.isEmpty()) space = true; continue; }
            if (Character.isISOControl(value) || Character.isLowSurrogate(value)) continue;
            if (space && result.length() < limit) result.append(' ');
            space = false;
            if (Character.isHighSurrogate(value)) {
                if (index + 1 < text.length() && Character.isLowSurrogate(text.charAt(index + 1)) && result.length() + 2 <= limit)
                    result.append(value).append(text.charAt(++index));
            } else if (result.length() < limit) result.append(value);
        }
        return result.toString().strip();
    }
    private static String typeLabel(int type) {
        return switch (type) {
            case 1 -> "文字"; case 2 -> "图片"; case 3 -> "语音"; case 4 -> "视频";
            case 5 -> "链接"; case 6 -> "位置"; case 7 -> "音乐"; case 8 -> "文件";
            case 10, 18 -> "笔记"; case 14 -> "聊天记录"; case 19 -> "小程序";
            default -> "类型" + type;
        };
    }
    static HostGroupLeaveFavoriteMedia.MediaData mediaData(byte[] bytes) {
        Wire favorite = new Wire(bytes);
        while (favorite.next()) if (favorite.field == 2 && favorite.wire == 2) {
            Wire data = favorite.child();
            String id = "", title = "", extension = "", owner = "";
            int nativeType = 0;
            while (data.next()) {
                if (data.field == 15 && data.wire == 0) nativeType = (int) data.number;
                else if (data.wire == 2 && (data.field == 20 || data.field == 1 || data.field == 16 || data.field == 17)) {
                    if (data.length > 4096) throw new Capacity("收藏媒体字段超过 4 KiB 读取额度，已保留选择。");
                    String text = data.text();
                    if (!GroupLeaveFavoritesProtocol.validText(text, 4096)) throw new IllegalArgumentException("Invalid favorite media scalar");
                    switch (data.field) {
                        case 20 -> id = text; case 1 -> title = text; case 16 -> extension = text; case 17 -> owner = text;
                        default -> { }
                    }
                }
            }
            return new HostGroupLeaveFavoriteMedia.MediaData(id, nativeType, title, extension, owner);
        }
        return null;
    }

    private HostGroupLeaveFavoriteMetadata() { }
}
