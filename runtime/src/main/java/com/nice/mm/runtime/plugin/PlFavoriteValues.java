package com.nice.mm.runtime.plugin;

import android.text.Html;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Source favorite display projection. Raw native objects never cross the script boundary. */
final class PlFavoriteValues {
    private static final int TITLE = 160, TAGS = 8, TAG_CHARS = 24;
    private static final Pattern CONTROLS = Pattern.compile("[\\x00-\\x08\\x0b\\x0c\\x0e-\\x1f\\x7f]");
    private static final Pattern SPACE = Pattern.compile("\\s+");
    private static final Pattern IDS = Pattern.compile("(?:wxid_[A-Za-z0-9_-]+|gh_[A-Za-z0-9_-]+|(?<![A-Za-z0-9_-])[A-Za-z0-9_-]+@(?:im\\.)?chatroom)");
    private static final Pattern HEX = Pattern.compile("[0-9a-fA-F]{16,}");
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{24,}");
    private static final Set<String> EXTENSIONS = Set.of("silk", "amr", "mp3", "mp4", "jpg", "jpeg", "png", "gif", "htm", "html");
    private static final List<String> DEFAULT_TITLE = List.of("title", "desc", "datatitle", "description", "content", "filename", "fileName");
    private static final Map<Integer, List<String>> TITLE_TAGS = Map.of(
            1, List.of("desc", "content", "title"),
            5, List.of("pagetitle", "datatitle", "title", "pagedesc", "datadesc"),
            6, List.of("label", "poiname", "locationname", "title", "desc"),
            7, List.of("datatitle", "songname", "title", "datadesc", "desc"),
            8, List.of("datatitle", "filename", "fileName", "title", "datadesc", "desc"),
            19, List.of("datatitle", "title", "sourcedisplayname", "appname", "desc"));
    private static final List<String> SEMANTIC_TAGS = List.of("title", "desc", "description", "content", "filename", "appname", "sourcename", "locationname");
    private static final Map<String, Section> SECTIONS = sections();

    @FunctionalInterface interface Names { String name(String group, String member) throws Exception; }
    record Draft(long localId, int type, long time, long bytes, String title, String group, String contact,
                 String duration, List<Integer> ids, boolean hasCustomTags, List<String> fallback) { }

    private final ClassLoader hostLoader;
    private final Map<Class<?>, List<Field>> members = new HashMap<>();
    private final SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());

    PlFavoriteValues(ClassLoader hostLoader) { this.hostLoader = hostLoader; }

    Draft draft(Object row, long localId, int type, long time, long bytes, int tagCapacity) throws Exception {
        Object proto = value(row, "field_favProto");
        Object tags = value(row, "field_tagProto");
        Object data = first(value(proto, "f"));
        String xml = text(row, "field_xml");
        String title = title(row, proto, data, type, xml);
        List<Integer> ids = new ArrayList<>();
        if (value(tags, "f") instanceof Collection<?> rawIds) {
            for (Object element : rawIds) if (element instanceof Number n && n.intValue() > 0) {
                if (ids.size() >= tagCapacity) throw new IllegalArgumentException("Favorite tag capacity");
                ids.add(n.intValue());
            }
        }
        var fallback = new LinkedHashSet<String>();
        boolean custom = false;
        if (value(tags, "e") instanceof Collection<?> rawNames) {
            for (Object element : rawNames) {
                if (!(element instanceof String name)) continue;
                custom = true;
                addTag(fallback, decode(name));
                if (fallback.size() == TAGS) break;
            }
        }
        if (!custom) SECTIONS.get("taglist").each(xml, 0, xml.length(), (start, end) ->
                SECTIONS.get("tag").each(xml, start, end, (a, b) -> {
                    addTag(fallback, decode(decode(xml.substring(a, b))));
                    return fallback.size() == TAGS;
                }));
        String[] source = {"", ""};
        walk(row, 3, str -> {
            Matcher matcher = IDS.matcher(str);
            while (matcher.find()) {
                boolean group = str.regionMatches(matcher.end() - 9, "@chatroom", 0, 9)
                        || str.regionMatches(matcher.end() - 12, "@im.chatroom", 0, 12);
                if (source[group ? 0 : 1].isEmpty()) {
                    if (matcher.end() - matcher.start() > 512)
                        throw new IllegalArgumentException("Favorite source identifier capacity");
                    source[group ? 0 : 1] = matcher.group();
                }
                if (!source[0].isEmpty() && !source[1].isEmpty()) return true;
            }
            return false;
        });
        if (time > 0 && time < 10_000_000_000L) time *= 1000;
        String label = label(type);
        Object voice = type == 3 ? firstCollection(proto) : null;
        return new Draft(localId, type, time, bytes, title.isBlank() ? label + "收藏" : title,
                source[0], source[1], duration(value(voice, "y", "duration", "length")), ids, custom, List.copyOf(fallback));
    }

    Map<String, Object> render(Draft row, Map<Integer, String> tagNames, Names names) throws Exception {
        var tags = new LinkedHashSet<String>();
        boolean resolved = false;
        for (int id : row.ids()) {
            String value = tagNames.get(id);
            if (value != null) {
                resolved = true;
                addTag(tags, decode(value));
            }
            if (tags.size() == TAGS) break;
        }
        // XML is a fallback only if no ID was resolved and the source stored no user-defined tags.
        if (!resolved || row.hasCustomTags()) for (String value : row.fallback()) {
            if (tags.size() == TAGS) break;
            addTag(tags, value);
        }
        String label = label(row.type());
        var summary = new LinkedHashSet<String>();
        summary.add(label);
        if (!row.duration().isEmpty()) summary.add(row.duration());
        String group = row.group(), contact = row.contact();
        if (!group.isEmpty()) summary.add(withId(cleanName(names.name(null, group), group), group));
        if (!contact.isEmpty()) {
            String global = cleanName(names.name(null, contact), contact);
            String inRoom = group.isEmpty() ? "" : cleanName(names.name(group, contact), contact);
            String display = global.isEmpty() ? inRoom : inRoom.isEmpty() || global.equals(inRoom) ? global : global + " / " + inRoom;
            summary.add(withId(display, contact));
        }
        String rawSummary = String.join(" · ", summary);
        String display = rawSummary;
        if (row.time() > 0) display += " · " + date.format(new Date(row.time()));
        if (row.bytes() > 0) display += " · " + size(row.bytes());
        var result = new LinkedHashMap<String, Object>();
        result.put("localId", row.localId()); result.put("id", row.localId()); result.put("type", row.type());
        result.put("typeLabel", label); result.put("title", row.title()); result.put("summary", display);
        result.put("rawTitle", row.title()); result.put("rawSummary", rawSummary);
        result.put("totalSizeBytes", row.bytes()); result.put("updateTimeMillis", row.time());
        var renderedTags = new ArrayList<String>(tags.size());
        for (String tag : tags) renderedTags.add(truncate(tag, TAG_CHARS));
        result.put("tags", renderedTags);
        return result;
    }

    static String tagName(String raw) {
        String decoded = decode(raw);
        return readable(decoded) ? truncate(decoded, TAG_CHARS) : "";
    }
    private static void addTag(Set<String> names, String name) { if (readable(name)) names.add(name); }
    private static String cleanName(String raw, String id) {
        String decoded = decode(raw);
        return readable(decoded) && !decoded.equals(id) ? decoded : "";
    }
    private static String withId(String display, String id) { return display.isEmpty() ? id : display + "（" + id + "）"; }

    private String title(Object row, Object proto, Object data, int type, String xml) throws Exception {
        if (type == 5 || type == 8 || type == 19) {
            String v = xmlTitle(type, xml);
            if (!v.isEmpty()) return v;
        }
        String v = switch (type) {
            case 1 -> text(proto, "s");
            case 5 -> text(value(proto, "j"), "d");
            case 6 -> or(text(proto, "o"), text(value(proto, "h"), "o", "j"));
            case 8, 19 -> or(text(proto, "q"), text(data, "d", "f"));
            case 10, 11 -> text(value(proto, "y"), "d", "f");
            case 12, 15 -> text(value(proto, "C"), "d");
            case 14 -> or(text(row, "field_fromUser"), or(text(proto, "q"), text(data, "d", "f")));
            case 20 -> text(value(proto, "M"), "v", "f");
            case 24 -> text(value(proto, "P"), "j", "i", "g");
            default -> text(data, "d", "f");
        };
        v = snippet(v);
        if (!v.isEmpty()) return v;
        v = xmlTitle(type, xml);
        if (!v.isEmpty()) return v;
        if (type == 1) {
            v = readableString(proto, true);
            if (!v.isEmpty()) return v;
        }
        // Source fallback uses document order, not the priority order used by xmlTitle.
        String[] best = {""};
        int[] first = {xml.length()};
        for (String name : SEMANTIC_TAGS) SECTIONS.get(name).each(xml, 0, xml.length(), (a, b) -> {
            if (a >= first[0]) return true;
            String candidate = xmlSnippet(xml, a, b);
            if (!userContent(candidate)) return false;
            first[0] = a;
            best[0] = candidate;
            return true;
        });
        if (!best[0].isEmpty()) return best[0];
        v = readableString(firstCollection(proto), false);
        if (v.isEmpty()) v = readableString(proto, false);
        return v.isEmpty() && type == 3 ? "语音收藏" : v;
    }

    private static String xmlTitle(int type, String xml) {
        for (String name : TITLE_TAGS.getOrDefault(type, DEFAULT_TITLE)) {
            String[] text = {""};
            SECTIONS.get(name).each(xml, 0, xml.length(), (a, b) -> {
                text[0] = xmlSnippet(xml, a, b);
                return true; // The source checks only the first occurrence of each preferred tag.
            });
            if (!text[0].isEmpty()) return text[0];
        }
        return "";
    }
    private static String xmlSnippet(String xml, int start, int end) {
        String text = xml.substring(start, end).trim();
        if (text.startsWith("<![CDATA[")) text = text.substring(9);
        if (text.endsWith("]]>")) text = text.substring(0, text.length() - 3);
        return snippet(text);
    }
    @FunctionalInterface private interface TextRange { boolean accept(int start, int end); }
    private record Section(Pattern open, Pattern close) {
        Section(String name) {
            this(Pattern.compile("<" + name + "(?:\\s[^<>]*+)?>", Pattern.CASE_INSENSITIVE),
                    Pattern.compile("</" + name + ">", Pattern.CASE_INSENSITIVE));
        }
        boolean each(String xml, int start, int end, TextRange accept) {
            Matcher left = open.matcher(xml).region(start, end);
            Matcher right = close.matcher(xml).region(start, end);
            while (left.find() && right.region(left.end(), end).find()) {
                if (accept.accept(left.end(), right.start())) return true;
                left.region(right.end(), end);
            }
            return false;
        }
    }
    private static Map<String, Section> sections() {
        var sections = new HashMap<String, Section>();
        for (var names : TITLE_TAGS.values()) for (String name : names) sections.put(name, new Section(name));
        for (var names : List.of(DEFAULT_TITLE, SEMANTIC_TAGS, List.of("taglist", "tag")))
            for (String name : names) sections.put(name, new Section(name));
        return sections;
    }
    private String readableString(Object root, boolean longest) throws Exception {
        String[] result = {""};
        walk(root, 2, raw -> {
            String value = snippet(raw);
            if (!userContent(value)) return false;
            if (value.length() > result[0].length()) result[0] = value;
            return !longest;
        });
        return result[0];
    }
    private void walk(Object root, int depth, Predicate<String> accept) throws Exception {
        walk(root, depth, Collections.newSetFromMap(new IdentityHashMap<>()), accept);
    }
    private boolean walk(Object root, int depth, Set<Object> visited, Predicate<String> accept) throws Exception {
        if (root == null || depth < 0 || !visited.add(root)) return false;
        if (root instanceof String string) return accept.test(string);
        if (depth == 0) return false;
        if (root instanceof Collection<?> collection) {
            for (Object v : collection) if (walk(v, depth - 1, visited, accept)) return true;
        } else if (root instanceof Object[] array) {
            for (Object v : array) if (walk(v, depth - 1, visited, accept)) return true;
        } else {
            for (Field field : fields(root.getClass())) if (!field.getType().isPrimitive()
                    && walk(field.get(root), depth - 1, visited, accept)) return true;
        }
        return false;
    }
    private List<Field> fields(Class<?> cls) {
        if (cls.getClassLoader() != hostLoader || cls.isArray()) return List.of();
        return members.computeIfAbsent(cls, actual -> {
            var fields = new ArrayList<Field>();
            for (Class<?> c = actual; c != null && c.getClassLoader() == hostLoader; c = c.getSuperclass()) {
                for (Field field : c.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers())) continue;
                    field.setAccessible(true);
                    fields.add(field);
                }
            }
            return fields;
        });
    }
    private Object value(Object row, String... names) throws Exception {
        if (row == null) return null;
        for (String name : names) for (Field field : fields(row.getClass())) if (field.getName().equals(name)) {
            Object v = field.get(row);
            if (v != null) return v;
        }
        return null;
    }
    private String text(Object row, String... names) throws Exception {
        for (String name : names) if (value(row, name) instanceof String s && !s.isBlank()) return s;
        return "";
    }
    private Object firstCollection(Object row) throws Exception {
        if (row == null) return null;
        for (Field field : fields(row.getClass())) if (Collection.class.isAssignableFrom(field.getType())) {
            Object first = first(field.get(row));
            if (first != null) return first;
        }
        return null;
    }
    private static Object first(Object collection) {
        if (collection instanceof Collection<?> values) for (Object v : values) if (v != null) return v;
        return null;
    }
    private static boolean userContent(String s) {
        String lower = s.toLowerCase(Locale.US);
        return s.length() >= 2 && !EXTENSIONS.contains(lower) && !lower.startsWith("wxid_") && !lower.endsWith("@chatroom")
                && !lower.startsWith("content://") && !s.startsWith("/") && !s.startsWith(".")
                && !(s.length() >= 3 && Character.isLetter(s.charAt(0)) && s.charAt(1) == ':' && "/\\".indexOf(s.charAt(2)) >= 0)
                && !HEX.matcher(s.replace(" ", "")).matches() && !TOKEN.matcher(s).matches();
    }
    private static String or(String a, String b) { return a.isBlank() ? b : a; }
    private static String snippet(String raw) { return truncate(decode(raw), TITLE); }
    private static String truncate(String text, int max) { return text.length() <= max ? text : text.substring(0, max); }
    private static boolean readable(String value) { return value.chars().anyMatch(Character::isLetterOrDigit); }
    private static String decode(String raw) {
        if (PlScriptSettings.isBlank(raw)) return "";
        String decoded = Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString().replace('\ufffc', ' ');
        return PlScriptCompatibility.trimSpaces(SPACE.matcher(CONTROLS.matcher(decoded).replaceAll("")).replaceAll(" "));
    }
    private static String duration(Object raw) {
        if (!(raw instanceof Number n) || n.longValue() <= 0) return "";
        long value = n.longValue();
        long seconds = (Math.min(Integer.MAX_VALUE, value <= 600 ? value * 1000 : value) + 999) / 1000;
        if (seconds < 60) return seconds + "秒";
        long minutes = seconds / 60;
        return seconds % 60 == 0 ? minutes + "分钟" : minutes + "分" + seconds % 60 + "秒";
    }
    private static String size(long bytes) {
        double n = bytes;
        int i = 0;
        while (n >= 1024 && i < 3) { n /= 1024; i++; }
        String value = n >= 100 || n % 1 == 0 ? Integer.toString((int) n) : String.format(Locale.US, "%.1f", n);
        return value + " " + List.of("B", "KB", "MB", "GB").get(i);
    }
    private static String label(int type) {
        return switch (type) {
            case 1 -> "文字"; case 2 -> "图片"; case 3 -> "语音"; case 4 -> "视频"; case 5 -> "链接";
            case 6 -> "位置"; case 7 -> "音乐"; case 8 -> "文件"; case 10, 18 -> "笔记";
            case 14 -> "聊天记录"; case 19 -> "小程序"; default -> "类型" + type;
        };
    }
}
