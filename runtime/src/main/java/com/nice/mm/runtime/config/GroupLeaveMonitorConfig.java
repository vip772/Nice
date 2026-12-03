package com.nice.mm.runtime.config;

import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;
import org.json.*;

/** Validates and migrates membership text/card settings. No media ownership or I/O. */
public final class GroupLeaveMonitorConfig {
    private static final String FEATURE = "group_leave_monitor.";
    private static final Pattern GROUP_ID = Pattern.compile("[^\\p{Cntrl}\\s]{1,256}");
    private static final Set<String> GLOBAL_GROUP_LISTS = Set.of(
            "notice_groups", "listen_groups", "join_disabled_groups", "left_disabled_groups");
    private static final Set<String> OVERRIDE_FIELDS = Set.of("promptType", "bothOrder", "joinText", "leftText",
            "joinCardTitle", "joinCardDesc", "leftCardTitle", "leftCardDesc");
    private static final Set<String> TEMPLATE_FIELDS = Set.of("id", "name", "enabled", "joinEnabled", "leftEnabled",
            "promptType", "bothOrder", "joinText", "leftText", "joinCardTitle", "joinCardDesc", "leftCardTitle", "leftCardDesc");
    private static final Set<String> BINDING_FIELDS = Set.of("groupId", "label", "templateId");
    private static final Set<String> RETIRED = Set.of("mediaMode", "mediaOrder", "mediaSequence", "joinImages", "leftImages",
            "joinVoices", "leftVoices", "joinEmojis", "leftEmojis", "joinVideos", "leftVideos", "joinFiles", "leftFiles",
            "joinFavorites", "leftFavorites", "delayMode", "promptDelayMs", "imageDelayMs", "voiceDelayMs",
            "emojiDelayMs", "videoDelayMs", "fileDelayMs", "favoriteDelayMs");
    private static final List<String> OLD_MEDIA = List.of("joinImages", "leftImages", "joinVoices", "leftVoices",
            "joinEmojis", "leftEmojis", "joinVideos", "leftVideos", "joinFiles", "leftFiles");
    private GroupLeaveMonitorConfig() { }

    public static void validateConfiguration(Map<String, ?> configuration) throws IOException {
        for (var entry : configuration.entrySet()) {
            if (!entry.getKey().startsWith(FEATURE)) continue;
            String name = entry.getKey().substring(FEATURE.length());
            if (name.equals("group_overrides")) validateOverrides(entry.getValue());
            else if (name.equals("reply_templates")) validateTemplates(entry.getValue());
            else if (name.equals("reply_template_bindings")) validateBindings(entry.getValue());
            else if (GLOBAL_GROUP_LISTS.contains(name)) validateGroupList(entry.getValue(), name);
        }
        validateGroupCapacity(configuration);
    }

    /** Remove only retired nested keys; preserve every surviving rule and binding. */
    public static Map<String, Object> migrate(Map<String, Object> values) throws IOException {
        Map<String, Object> result = new TreeMap<>(values);
        for (String field : List.of("group_overrides", "reply_templates")) {
            Object value = values.get(FEATURE + field);
            if (value == null) continue;
            boolean changed = false;
            if (field.equals("group_overrides")) {
                JSONObject root = asObject(value, field);
                for (Iterator<String> keys = root.keys(); keys.hasNext();) changed |= retire(asObject(root.opt(keys.next()), field));
                if (changed) result.put(FEATURE + field, root.toString());
            } else {
                JSONArray root = asArray(value, field);
                for (int i = 0; i < root.length(); i++) changed |= retire(asObject(root.opt(i), field));
                if (changed) result.put(FEATURE + field, root.toString());
            }
        }
        validateConfiguration(result);
        return Collections.unmodifiableMap(result);
    }
    private static boolean retire(JSONObject item) {
        boolean changed = false;
        for (String field : RETIRED) if (item.has(field)) { item.remove(field); changed = true; }
        return changed;
    }

    /** Old archives may contain only these obsolete references; unrelated extra files still fail. */
    static Set<String> retiredMediaReferences(Map<String, Object> legacy) throws IOException {
        Set<String> refs = new HashSet<>();
        for (String field : OLD_MEDIA) {
            String snake = field.replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
            Object value = legacy.get(FEATURE + snake);
            if (value instanceof String text && !text.isBlank()) collectOldArray(asArray(text, snake), refs);
        }
        Object raw = legacy.get(FEATURE + "group_overrides");
        if (raw != null) {
            JSONObject overrides = asObject(raw, "group_overrides");
            for (Iterator<String> keys = overrides.keys(); keys.hasNext();) collectOld(asObject(overrides.opt(keys.next()), "override"), refs);
        }
        raw = legacy.get(FEATURE + "reply_templates");
        if (raw != null) {
            JSONArray templates = asArray(raw, "reply_templates");
            for (int i = 0; i < templates.length(); i++) collectOld(asObject(templates.opt(i), "template"), refs);
        }
        return refs;
    }
    private static void collectOld(JSONObject item, Set<String> refs) throws IOException {
        for (String field : OLD_MEDIA) if (item.has(field)) collectOldArray(asArray(item.opt(field), field), refs);
    }
    private static void collectOldArray(JSONArray array, Set<String> refs) throws IOException {
        if (array.length() > 64) throw new IOException("Invalid retired group media capacity");
        for (int i = 0; i < array.length(); i++) {
            Object value = array.opt(i);
            if (!(value instanceof String ref) || !ref.matches("nice-media:[a-f0-9]{64}(\\.[a-z0-9]{1,10})?"))
                throw new IOException("Invalid retired group media reference");
            refs.add(ref.substring("nice-media:".length()));
            if (refs.size() > 64) throw new IOException("Retired group media capacity");
        }
    }
    private static void validateOverrides(Object value) throws IOException {
        JSONObject root = asObject(value, "group_overrides");
        for (Iterator<String> keys = root.keys(); keys.hasNext();) {
            String groupId = keys.next();
            if (!GROUP_ID.matcher(groupId).matches()) throw new IOException("Invalid group override identity");
            validateOverride(root.opt(groupId));
        }
    }

    private static void validateOverride(Object value) throws IOException {
        JSONObject object = asObject(value, "group override");
        for (Iterator<String> keys = object.keys(); keys.hasNext();) {
            String field = keys.next();
            if (!OVERRIDE_FIELDS.contains(field)) throw new IOException("Unsupported group override field");
            validateField(object, field, true);
        }
    }

    private static void validateTemplates(Object value) throws IOException {
        JSONArray array = asArray(value, "reply_templates");
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = asObject(array.opt(i), "reply template");
            for (Iterator<String> keys = item.keys(); keys.hasNext();) {
                String field = keys.next();
                if (!TEMPLATE_FIELDS.contains(field)) throw new IOException("Unsupported reply template field");
            }
            requireText(item, "id", 128);
            String templateId = item.optString("id", "");
            if (!ids.add(templateId)) throw new IOException("Duplicate reply template identity");
            requireText(item, "name", 4096);
            for (String field : TEMPLATE_FIELDS) if (item.has(field)) validateField(item, field, false);
        }
    }

    private static void validateBindings(Object value) throws IOException {
        JSONArray array = asArray(value, "reply_template_bindings");
        Set<String> groups = new HashSet<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = asObject(array.opt(i), "reply template binding");
            for (Iterator<String> keys = item.keys(); keys.hasNext();) {
                if (!BINDING_FIELDS.contains(keys.next())) throw new IOException("Unsupported reply binding field");
            }
            String groupId = requireText(item, "groupId", 256);
            requireText(item, "label", 4096);
            requireText(item, "templateId", 128);
            if (!GROUP_ID.matcher(groupId).matches() || !groups.add(groupId))
                throw new IOException("Duplicate reply binding group");
        }
    }

    private static void validateField(JSONObject object, String field, boolean override) throws IOException {
        try {
            if (field.equals("enabled") || field.equals("joinEnabled") || field.equals("leftEnabled")) {
                if (!(object.get(field) instanceof Boolean)) throw new IOException("Invalid reply flag");
            } else if (field.equals("promptType") || field.equals("bothOrder") || field.equals("joinText")
                    || field.equals("leftText") || field.equals("joinCardTitle") || field.equals("joinCardDesc")
                    || field.equals("leftCardTitle") || field.equals("leftCardDesc")
                    || field.equals("id") || field.equals("name")) {
                Object value = object.get(field);
                if (!(value instanceof String) || ((String) value).length() > (field.equals("id") ? 128 : 32768)
                        || ((String) value).indexOf('\u0000') >= 0) throw new IOException("Invalid reply text field");
                String text = (String) value;
                if (field.equals("promptType") && !set("global", "text", "card", "both").contains(text))
                    throw new IOException("Unsupported prompt type");
                if (field.equals("bothOrder") && !set("text_first", "card_first").contains(text))
                    throw new IOException("Unsupported prompt order");

            }
        } catch (JSONException invalid) {
            throw new IOException("Invalid reply field", invalid);
        }
    }

    private static void validateGroupList(Object value, String field) throws IOException {
        if (!(value instanceof String text)) throw new IOException("Invalid group list");
        if (text.length() > 32768 || text.indexOf('\u0000') >= 0) throw new IOException("Group list capacity");
        if (text.isBlank()) return;
        Set<String> groups = new HashSet<>();
        for (String raw : text.split("[|,]", -1)) {
            String group = raw.trim();
            if (!GROUP_ID.matcher(group).matches() || !groups.add(group))
                throw new IOException("Invalid group identity");
            if (groups.size() > 512) throw new IOException("Group list capacity");
        }
    }

    private static void validateGroupCapacity(Map<String, ?> configuration) throws IOException {
        Set<String> groups = new HashSet<>();
        for (String field : GLOBAL_GROUP_LISTS) {
            Object value = configuration.get(FEATURE + field);
            if (value == null) continue;
            if (!(value instanceof String text)) throw new IOException("Invalid group list");
            if (text.isBlank()) continue;
            for (String raw : text.split("[|,]", -1)) {
                groups.add(raw.trim());
                if (groups.size() > 512) throw new IOException("Group monitor group capacity");
            }
        }
        Object value = configuration.get(FEATURE + "group_overrides");
        if (value == null) return;
        JSONObject overrides = asObject(value, "group_overrides");
        for (Iterator<String> keys = overrides.keys(); keys.hasNext();) {
            groups.add(keys.next());
            if (groups.size() > 512) throw new IOException("Group monitor group capacity");
        }
    }

    private static JSONObject asObject(Object value, String field) throws IOException {
        if (value instanceof JSONObject object) return object;
        if (!(value instanceof String text) || text.isBlank()) throw new IOException("Invalid " + field);
        Object parsed = parse(text, field);
        if (!(parsed instanceof JSONObject object)) throw new IOException("Invalid " + field);
        return object;
    }

    private static JSONArray asArray(Object value, String field) throws IOException {
        if (value instanceof JSONArray array) return array;
        if (!(value instanceof String text) || text.isBlank()) throw new IOException("Invalid " + field);
        Object parsed = parse(text, field);
        if (!(parsed instanceof JSONArray array)) throw new IOException("Invalid " + field);
        return array;
    }

    private static Object parse(String text, String field) throws IOException {
        try {
            JSONTokener parser = new JSONTokener(text);
            Object value = parser.nextValue();
            if (parser.nextClean() != 0) throw new IOException("Trailing JSON in " + field);
            return value;
        } catch (JSONException invalid) {
            throw new IOException("Invalid JSON in " + field, invalid);
        }
    }

    private static String requireText(JSONObject object, String field, int max) throws IOException {
        try {
            Object value = object.get(field);
            if (!(value instanceof String text) || text.isBlank() || text.length() > max
                    || text.indexOf('\u0000') >= 0) throw new IOException("Invalid " + field);
            return text;
        } catch (JSONException invalid) { throw new IOException("Missing " + field, invalid); }
    }

    private static Set<String> set(String... values) {
        return Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(values)));
    }
}
