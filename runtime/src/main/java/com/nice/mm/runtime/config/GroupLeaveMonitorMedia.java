package com.nice.mm.runtime.config;

import android.content.Context;
import android.net.Uri;
import android.webkit.MimeTypeMap;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

/**
 * Structural and bounded validation for the group membership monitor's attachment graph.
 *
 * <p>The ordinary settings are strings because they are stored by the typed Nice schema. The
 * media settings are JSON arrays of content-addressed {@code nice-media:} references. Arrays
 * inside overrides and templates are deliberately real JSON arrays, rather than JSON strings.
 * Favorite values are WeChat-local numeric ids separated by {@code |} or {@code ,}; they never identify a
 * portable attachment.</p>
 */
public final class GroupLeaveMonitorMedia {
    public static final int MAX_ATTACHMENTS = com.nice.mm.core.feature.GroupLeaveMonitorSettings.MAX_MEDIA_ATTACHMENTS;
    public static final long MAX_TOTAL_BYTES = com.nice.mm.core.feature.GroupLeaveMonitorSettings.MAX_MEDIA_TOTAL_BYTES;
    private static final long MAX_FILE_BYTES = 100L * 1024L * 1024L;
    private static final String PREFIX = PaymentMediaStore.PREFIX;
    private static final String FEATURE = "group_leave_monitor.";
    private static final Pattern MEDIA_ID = Pattern.compile(
            "[a-f0-9]{64}(?:\\.[a-z0-9]{1,10})?");
    private static final Pattern GROUP_ID = Pattern.compile("[^\\p{Cntrl}\\s]{1,256}");
    private static final Pattern FAVORITE_ID = Pattern.compile("[0-9]+");

    private static final Set<String> GLOBAL_MEDIA = set(
            "join_images", "left_images", "join_voices", "left_voices",
            "join_emojis", "left_emojis", "join_videos", "left_videos",
            "join_files", "left_files");
    private static final Set<String> GLOBAL_FAVORITES = set("join_favorites", "left_favorites");
    private static final Set<String> GLOBAL_GROUP_LISTS = set(
            "notice_groups", "listen_groups", "join_disabled_groups", "left_disabled_groups");
    private static final Set<String> OVERRIDE_MEDIA = set(
            "joinImages", "leftImages", "joinVoices", "leftVoices", "joinEmojis", "leftEmojis",
            "joinVideos", "leftVideos", "joinFiles", "leftFiles");
    private static final Set<String> OVERRIDE_FAVORITES = set("joinFavorites", "leftFavorites");
    private static final Set<String> OVERRIDE_FIELDS = set(
            "promptType", "bothOrder", "joinText", "leftText", "joinCardTitle", "joinCardDesc",
            "leftCardTitle", "leftCardDesc", "mediaMode", "mediaOrder", "mediaSequence",
            "joinImages", "leftImages", "joinVoices", "leftVoices", "joinEmojis", "leftEmojis",
            "joinVideos", "leftVideos", "joinFiles", "leftFiles", "joinFavorites", "leftFavorites",
            "delayMode", "promptDelayMs", "imageDelayMs", "voiceDelayMs",
            "emojiDelayMs", "videoDelayMs", "fileDelayMs", "favoriteDelayMs");
    private static final Set<String> TEMPLATE_FIELDS = set(
            "id", "name", "enabled", "joinEnabled", "leftEnabled", "promptType", "bothOrder",
            "joinText", "leftText", "joinCardTitle", "joinCardDesc", "leftCardTitle", "leftCardDesc",
            "mediaMode", "mediaOrder", "mediaSequence", "joinImages", "leftImages", "joinVoices",
            "leftVoices", "joinEmojis", "leftEmojis", "joinVideos", "leftVideos", "joinFiles",
            "leftFiles", "joinFavorites", "leftFavorites", "delayMode", "promptDelayMs",
            "imageDelayMs", "voiceDelayMs", "emojiDelayMs", "videoDelayMs", "fileDelayMs",
            "favoriteDelayMs");
    private static final Set<String> BINDING_FIELDS = set("groupId", "label", "templateId");

    private GroupLeaveMonitorMedia() { }

    /** Returns referenced content identities without the {@code nice-media:} prefix. */
    public static Set<String> referenceIds(Map<String, ?> configuration) throws IOException {
        if (configuration == null) throw new IOException("Missing group monitor configuration");
        Set<String> result = new TreeSet<>();
        for (String field : GLOBAL_MEDIA) {
            Object value = configuration.get(FEATURE + field);
            if (value == null) continue;
            addGlobalMedia(result, value, FEATURE + field);
        }
        collectOverrides(result, configuration.get(FEATURE + "group_overrides"));
        collectTemplates(result, configuration.get(FEATURE + "reply_templates"));
        limit(result);
        return result;
    }

    /** Validates collection shape, source field names, value types, and the feature attachment cap. */
    public static void validateConfiguration(Map<String, ?> configuration) throws IOException {
        if (configuration == null) throw new IllegalArgumentException("Missing group monitor configuration");
        for (Map.Entry<String, ?> entry : configuration.entrySet()) {
            String key = entry.getKey();
            if (key == null || !key.startsWith(FEATURE)) continue;
            String name = key.substring(FEATURE.length());
            if (name.equals("group_overrides")) validateOverrides(entry.getValue());
            else if (name.equals("reply_templates")) validateTemplates(entry.getValue());
            else if (name.equals("reply_template_bindings")) validateBindings(entry.getValue());
            else if (GLOBAL_MEDIA.contains(name)) validateGlobalMedia(entry.getValue(), key);
            else if (GLOBAL_FAVORITES.contains(name)) validateFavorites(entry.getValue(), key);
            else if (GLOBAL_GROUP_LISTS.contains(name)) validateGroupList(entry.getValue(), key);
            else if (name.equals("media_sequence")) validateMediaSequence(entry.getValue(), key);
        }
        validateGroupCapacity(configuration);
        limit(referenceIds(configuration));
    }

    /** Validates that every group-monitor reference is present, bounded, and readable. */
    public static void validateReferences(Map<String, ?> configuration,
                                          Map<String, File> attachments) throws IOException {
        validateConfiguration(configuration);
        if (attachments == null) throw new IOException("Missing media attachments");
        long total = 0L;
        for (String id : referenceIds(configuration)) {
            File file = attachments.get(id);
            if (file == null || !file.isFile() || file.length() <= 0L || file.length() > MAX_FILE_BYTES)
                throw new IOException("Missing group monitor attachment");
            total += file.length();
            if (total > MAX_TOTAL_BYTES) throw new IOException("Group monitor media capacity");
        }
    }

    /**
     * Imports one replacement selection on the settings worker. The supplied snapshot has only
     * the destination field cleared; references retained by other fields still count. No partial
     * reference list escapes if a document fails. Ordinary media-store cleanup owns unused bytes.
     */
    public static List<String> importDocuments(Context context, List<Uri> documents, int mode,
                                                Map<String, ?> snapshot) throws IOException {
        if (context == null || documents == null || documents.isEmpty()
                || documents.size() > MAX_ATTACHMENTS || mode < 3 || mode > 7)
            throw new IOException("Invalid group monitor media selection");
        validateConfiguration(snapshot);
        PaymentMediaStore store = new PaymentMediaStore(context);
        Map<String, File> retained = new java.util.LinkedHashMap<>();
        for (String id : referenceIds(snapshot)) retained.put(id, store.resolve(id));
        validateReferences(snapshot, retained);
        Set<String> identities = new HashSet<>(retained.keySet());
        long[] bytes = {0L};
        for (File file : retained.values()) bytes[0] += file.length();
        List<String> extensions = new ArrayList<>(documents.size());
        String expected = switch (mode) {
            case 3, 6 -> "image/";
            case 4 -> "audio/";
            case 5 -> "video/";
            default -> "";
        };
        for (Uri document : documents) {
            if (document == null) throw new IOException("Missing group monitor document");
            String mime = context.getContentResolver().getType(document);
            if (!expected.isEmpty() && (mime == null || !mime.startsWith(expected)))
                throw new IOException("Group monitor document type mismatch");
            String extension = mime == null ? null : MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
            extension = extension == null ? "bin" : extension.toLowerCase(Locale.ROOT);
            extensions.add(extension.matches("[a-z0-9]{1,10}") ? extension : "bin");
        }
        List<String> result = new ArrayList<>(documents.size());
        for (int index = 0; index < documents.size(); index++) {
            String extension = extensions.get(index);
            String reference = store.importDocument(context, documents.get(index), extension,
                    MAX_FILE_BYTES, staged -> {
                        String identity = documentIdentity(staged, extension);
                        if (identities.contains(identity)) return;
                        if (identities.size() >= MAX_ATTACHMENTS
                                || staged.length() > MAX_TOTAL_BYTES - bytes[0])
                            throw new IOException("Group monitor media capacity");
                        identities.add(identity);
                        bytes[0] += staged.length();
                    });
            result.add(reference);
        }
        return List.copyOf(result);
    }

    private static String documentIdentity(File file, String extension) throws IOException {
        MessageDigest digest;
        try { digest = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
        try (FileInputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Media cancelled");
                digest.update(buffer, 0, count);
            }
        }
        StringBuilder identity = new StringBuilder(64 + extension.length() + 1);
        for (byte value : digest.digest()) {
            identity.append(Character.forDigit((value >>> 4) & 15, 16));
            identity.append(Character.forDigit(value & 15, 16));
        }
        return identity.append('.').append(extension).toString();
    }

    private static void validateGlobalMedia(Object value, String field) throws IOException {
        if (!(value instanceof String text)) throw new IOException("Invalid group monitor media type");
        if (text.isBlank()) return;
        Object parsed = parse(text, field);
        if (!(parsed instanceof JSONArray array)) throw new IOException("Group media must be an array");
        validateMediaArray(array, field, null);
    }

    private static void addGlobalMedia(Set<String> result, Object value, String field) throws IOException {
        if (!(value instanceof String text)) throw new IOException("Invalid group monitor media type");
        if (text.isBlank()) return;
        Object parsed = parse(text, field);
        if (!(parsed instanceof JSONArray array)) throw new IOException("Group media must be an array");
        validateMediaArray(array, field, result);
    }

    private static void validateOverrides(Object value) throws IOException {
        JSONObject root = asObject(value, "group_overrides");
        for (Iterator<String> keys = root.keys(); keys.hasNext();) {
            String groupId = keys.next();
            if (!GROUP_ID.matcher(groupId).matches()) throw new IOException("Invalid group override identity");
            validateOverride(root.opt(groupId));
        }
    }

    private static void collectOverrides(Set<String> result, Object value) throws IOException {
        if (value == null) return;
        JSONObject root = asObject(value, "group_overrides");
        try {
            for (Iterator<String> keys = root.keys(); keys.hasNext();) {
                JSONObject override = asObject(root.opt(keys.next()), "group override");
                for (String field : OVERRIDE_MEDIA) {
                    if (override.has(field)) validateMediaArray(override.getJSONArray(field), field, result);
                }
            }
        } catch (JSONException invalid) {
            throw new IOException("Invalid group override media", invalid);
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

    private static void collectTemplates(Set<String> result, Object value) throws IOException {
        if (value == null) return;
        JSONArray array = asArray(value, "reply_templates");
        try {
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = asObject(array.opt(i), "reply template");
                for (String field : OVERRIDE_MEDIA) {
                    if (item.has(field)) validateMediaArray(item.getJSONArray(field), field, result);
                }
            }
        } catch (JSONException invalid) {
            throw new IOException("Invalid reply template media", invalid);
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
            if (OVERRIDE_MEDIA.contains(field)) {
                validateMediaArray(object.getJSONArray(field), field, null);
            } else if (OVERRIDE_FAVORITES.contains(field)) {
                validateFavorites(object.get(field), field);
            } else if (field.equals("enabled") || field.equals("joinEnabled") || field.equals("leftEnabled")) {
                if (!(object.get(field) instanceof Boolean)) throw new IOException("Invalid reply flag");
            } else if (field.equals("promptDelayMs") || field.equals("imageDelayMs") || field.equals("voiceDelayMs")
                    || field.equals("emojiDelayMs") || field.equals("videoDelayMs") || field.equals("fileDelayMs")
                    || field.equals("favoriteDelayMs")) {
                requireInteger(object.get(field), 0L, 600000L, field);
            } else if (field.equals("mediaSequence")) {
                validateMediaSequence(object.get(field), field);
            } else if (field.equals("promptType") || field.equals("bothOrder") || field.equals("joinText")
                    || field.equals("leftText") || field.equals("joinCardTitle") || field.equals("joinCardDesc")
                    || field.equals("leftCardTitle") || field.equals("leftCardDesc") || field.equals("mediaMode")
                    || field.equals("mediaOrder") || field.equals("delayMode")
                    || field.equals("id") || field.equals("name")) {
                Object value = object.get(field);
                if (!(value instanceof String) || ((String) value).length() > (field.equals("id") ? 128 : 32768)
                        || ((String) value).indexOf('\u0000') >= 0) throw new IOException("Invalid reply text field");
                String text = (String) value;
                if (field.equals("promptType") && !set("global", "text", "card", "both").contains(text))
                    throw new IOException("Unsupported prompt type");
                if (field.equals("bothOrder") && !set("text_first", "card_first").contains(text))
                    throw new IOException("Unsupported prompt order");
                if (field.equals("mediaMode") && !set("global", "custom", "none").contains(text))
                    throw new IOException("Unsupported media mode");
                if (field.equals("mediaOrder") && !set("none", "before", "after").contains(text))
                    throw new IOException("Unsupported media order");
                if (field.equals("delayMode") && !set("global", "custom").contains(text))
                    throw new IOException("Unsupported delay mode");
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

    private static void validateMediaSequence(Object value, String field) throws IOException {
        if (!(value instanceof String text) || text.length() > 1024 || text.indexOf('\u0000') >= 0)
            throw new IOException("Invalid media sequence");
        int tokens = 1;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == ',') tokens++;
        if (tokens > 64) throw new IOException("Media sequence capacity");
    }

    private static void validateFavorites(Object value, String field) throws IOException {
        if (!(value instanceof String text)) throw new IOException("Invalid favorite list");
        if (text.length() > 65536 || text.indexOf('\u0000') >= 0) throw new IOException("Favorite list capacity");
        if (text.isEmpty()) return;
        String[] ids = text.split("[|,]", -1);
        if (ids.length > 64) throw new IOException("Favorite list capacity");
        for (String raw : ids) {
            String id = raw.trim();
            if (!FAVORITE_ID.matcher(id).matches()) throw new IOException("Invalid favorite identity");
            try {
                if (Long.parseLong(id) <= 0L) throw new IOException("Invalid favorite identity");
            } catch (NumberFormatException invalid) {
                throw new IOException("Invalid favorite identity", invalid);
            }
        }
    }

    private static void validateMediaArray(JSONArray array, String field, Set<String> result) throws IOException {
        if (array == null || array.length() > MAX_ATTACHMENTS) throw new IOException("Media sequence capacity");
        for (int i = 0; i < array.length(); i++) {
            Object raw = array.opt(i);
            if (!(raw instanceof String text) || !text.startsWith(PREFIX))
                throw new IOException("Invalid media reference");
            String id = text.substring(PREFIX.length());
            if (!MEDIA_ID.matcher(id).matches()) throw new IOException("Invalid media identity");
            if (result != null) { result.add(id); limit(result); }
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

    private static void requireInteger(Object value, long min, long max, String field) throws IOException {
        if (!(value instanceof Number number) || number.doubleValue() != Math.rint(number.doubleValue())
                || number.doubleValue() < min || number.doubleValue() > max)
            throw new IOException("Invalid " + field);
    }

    private static void limit(Set<String> ids) throws IOException {
        if (ids.size() > MAX_ATTACHMENTS) throw new IOException("Group monitor media capacity");
    }

    private static Set<String> set(String... values) {
        return Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(values)));
    }
}
