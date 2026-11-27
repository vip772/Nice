package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** Source-equivalent switches and a bounded, canonical identity-to-attachment map. */
public final class CustomFriendAvatarSettings {
    public static final String ID = "custom_friend_avatar";
    public static final String TITLE = "自定义头像";
    public static final String GROUP_ROUTE = "avatar-extension";
    public static final String ROUTE = GROUP_ROUTE + "/custom-avatar";
    public static final int MAX_AVATARS = 128;
    public static final int MAX_ID_CHARS = 512;
    public static final int MAX_DIMENSION = 1024;
    public static final long MAX_FILE_BYTES = 5L * 1024 * 1024;
    public static final long MAX_RAW_BYTES = 100L * 1024 * 1024;
    private static final Pattern REFERENCE = Pattern.compile("nice-media:[a-f0-9]{64}\\.png");
    private static final int MAX_ENCODED_CHARS = MAX_AVATARS * (MAX_ID_CHARS + 81);

    public static final SettingKey<Boolean> ENABLED = bool("enabled", false);
    public static final SettingKey<Boolean> CHAT = bool("chat", true);
    public static final SettingKey<Boolean> CONVERSATION = bool("conversation", true);
    public static final SettingKey<Boolean> CONTACTS = bool("contacts", true);
    public static final SettingKey<Boolean> PROFILE = bool("profile", true);
    public static final SettingKey<Boolean> MOMENTS = bool("moments", true);
    public static final SettingKey<Boolean> OTHER_UI = bool("other_ui", true);
    public static final SettingKey<Boolean> DESKTOP_SHORTCUT = bool("desktop_shortcut", true);
    public static final SettingKey<Boolean> NOTIFICATIONS = bool("notifications", true);
    public static final SettingKey<Boolean> MOMENTS_NOTIFICATIONS = bool("moments_notifications", true);
    public static final SettingKey<Boolean> CONVERSATION_MENU = bool("conversation_menu", true);
    public static final SettingKey<String> ENTRIES = new SettingKey<>(ID + ".entries", ID, String.class,
            "", 1, BackupPolicy.INCLUDE, CustomFriendAvatarSettings::validEntries);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, CHAT, CONVERSATION, CONTACTS,
            PROFILE, MOMENTS, OTHER_UI, DESKTOP_SHORTCUT, NOTIFICATIONS, MOMENTS_NOTIFICATIONS,
            CONVERSATION_MENU, ENTRIES);

    private CustomFriendAvatarSettings() { }

    private static SettingKey<Boolean> bool(String name, boolean defaultValue) {
        return new SettingKey<>(ID + "." + name, ID, Boolean.class, defaultValue,
                1, BackupPolicy.INCLUDE, value -> true);
    }

    /** Identities are opaque host keys, never filenames, paths, or an unchecked route suffix. */
    public static boolean validId(String value) {
        if (value == null || value.isEmpty() || value.length() > MAX_ID_CHARS || !value.equals(value.trim()))
            return false;
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (Character.isISOControl(character)) return false;
            if (Character.isHighSurrogate(character)) {
                if (++index >= value.length() || !Character.isLowSurrogate(value.charAt(index))) return false;
            } else if (Character.isLowSurrogate(character)) return false;
        }
        return true;
    }

    /** Reject malformed/duplicate/unsorted/over-capacity maps instead of silently dropping entries. */
    public static Map<String, String> entries(String encoded) {
        if (encoded == null || encoded.length() > MAX_ENCODED_CHARS)
            throw new IllegalArgumentException("Avatar mapping capacity");
        TreeMap<String, String> result = new TreeMap<>();
        if (encoded.isEmpty()) return Collections.unmodifiableMap(result);
        String previous = null;
        for (String line : encoded.split("\n", -1)) {
            int separator = line.indexOf('\t');
            if (separator < 1 || line.indexOf('\t', separator + 1) >= 0)
                throw new IllegalArgumentException("Invalid avatar mapping row");
            String id = line.substring(0, separator);
            String reference = line.substring(separator + 1);
            if (!validId(id) || !REFERENCE.matcher(reference).matches()
                    || previous != null && previous.compareTo(id) >= 0)
                throw new IllegalArgumentException("Invalid avatar mapping");
            if (result.size() >= MAX_AVATARS) throw new IllegalArgumentException("Avatar mapping capacity");
            result.put(id, reference);
            previous = id;
        }
        return Collections.unmodifiableMap(result);
    }

    public static String encode(Map<String, String> values) {
        if (values == null || values.size() > MAX_AVATARS) throw new IllegalArgumentException("Avatar mapping capacity");
        TreeMap<String, String> sorted = new TreeMap<>();
        for (var entry : values.entrySet()) {
            if (!validId(entry.getKey()) || entry.getValue() == null || !REFERENCE.matcher(entry.getValue()).matches())
                throw new IllegalArgumentException("Invalid avatar mapping");
            sorted.put(entry.getKey(), entry.getValue());
        }
        StringBuilder encoded = new StringBuilder();
        for (var entry : sorted.entrySet()) {
            if (encoded.length() > 0) encoded.append('\n');
            encoded.append(entry.getKey()).append('\t').append(entry.getValue());
        }
        return encoded.toString();
    }

    public static String withAvatar(String encoded, String id, String reference) {
        if (!validId(id) || reference == null) throw new IllegalArgumentException("Invalid avatar identity");
        TreeMap<String, String> next = new TreeMap<>(entries(encoded));
        if (reference.isEmpty()) next.remove(id); else next.put(id, reference);
        return encode(next);
    }

    private static boolean validEntries(String encoded) {
        try { entries(encoded); return true; }
        catch (IllegalArgumentException invalid) { return false; }
    }
}
