package com.nice.mm.runtime.config;

import java.util.UUID;

/** Read-only, bounded favorite picker transport owned by the settings entry. */
public final class GroupLeaveFavoritesProtocol {
    public static final int REQUEST = 25;
    public static final int VERSION = 1;
    public static final int OK = 0;
    public static final int FAILED = 1;
    public static final int ACCOUNT_CHANGED = 2;
    public static final int BUSY = 3;
    public static final int TYPE_ALL = 0;
    public static final int TYPE_OTHER = -1;
    public static final int MAX_PAGE_ITEMS = 20;
    public static final int MAX_PAGE_BYTES = 64 * 1024;
    public static final int MAX_ID_CHARS = 19;
    public static final int MAX_TITLE_CHARS = 256;
    public static final int MAX_SNIPPET_CHARS = 512;
    public static final int MAX_SEARCH_CHARS = 128;
    public static final int MAX_CURSOR_CHARS = 128;
    public static final int MAX_ACCOUNT_CHARS = 512;
    public static final int MAX_XML_BYTES = 64 * 1024;
    public static final int MAX_FAVORITE_PROTO_BYTES = 64 * 1024;
    public static final int MAX_TAG_PROTO_BYTES = 8 * 1024;
    public static final int MAX_SOURCE_BYTES = 64 * 1024;
    public static final int MAX_TAGS = 8;
    public static final int MAX_TAG_CHARS = 24;
    public static final String TASK_PARTITION = "settings.group_leave.favorites";
    public static final int TASK_CAPACITY = 2; // One running page and one queued page.
    public static final String WORKSPACE_PARTITION = "settings.group_leave.favorites.workspace";
    /** One running query's bounded XML decode, row objects and serialized page allowance. */
    public static final long WORKSPACE_BYTES = 2L * 1024 * 1024;
    public static final String METADATA_PARTITION = "settings.group_leave.favorites.metadata";
    /** Reflection handles, one bounded query session and two admitted request closures. */
    public static final long METADATA_BYTES = 32L * 1024;

    public record KeysetCursor(String namespace, long time, long id) { }

    private GroupLeaveFavoritesProtocol() { }

    public static boolean validType(int type) { return type >= TYPE_OTHER && type <= 255; }

    public static boolean validText(String text, int limit) {
        if (text == null || text.length() > limit) return false;
        for (int index = 0; index < text.length(); index++) {
            char value = text.charAt(index);
            if (value == 0) return false;
            if (Character.isHighSurrogate(value)) {
                if (++index >= text.length() || !Character.isLowSurrogate(text.charAt(index))) return false;
            } else if (Character.isLowSurrogate(value)) return false;
        }
        return true;
    }

    /** Positions are immutable within one random query namespace, so earlier pages remain replayable. */
    public static String encodeCursor(String namespace, long time, long id) {
        if (!validNamespace(namespace) || time < 0L || id <= 0L) throw new IllegalArgumentException("Invalid favorite cursor position");
        String token = namespace + ":" + Long.toString(time, 36) + ":" + Long.toString(id, 36);
        if (!validText(token, MAX_CURSOR_CHARS)) throw new IllegalArgumentException("Favorite cursor capacity");
        return token;
    }

    /** Returns null for malformed, non-canonical, negative-time or non-positive-id positions. */
    public static KeysetCursor decodeCursor(String token) {
        if (!validText(token, MAX_CURSOR_CHARS)) return null;
        int first = token.indexOf(':');
        int second = first < 0 ? -1 : token.indexOf(':', first + 1);
        if (first <= 0 || second <= first + 1 || token.indexOf(':', second + 1) >= 0) return null;
        String namespace = token.substring(0, first);
        String encodedTime = token.substring(first + 1, second);
        String encodedId = token.substring(second + 1);
        if (!validNamespace(namespace) || !base36(encodedTime) || !base36(encodedId)) return null;
        try {
            long time = Long.parseLong(encodedTime, 36);
            long id = Long.parseLong(encodedId, 36);
            if (time < 0L || id <= 0L || !Long.toString(time, 36).equals(encodedTime)
                    || !Long.toString(id, 36).equals(encodedId)) return null;
            return new KeysetCursor(namespace, time, id);
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    private static boolean validNamespace(String value) {
        if (value == null || value.length() != 36) return false;
        try { return UUID.fromString(value).toString().equals(value); }
        catch (IllegalArgumentException invalid) { return false; }
    }

    private static boolean base36(String value) {
        if (value.isEmpty()) return false;
        for (int index = 0; index < value.length(); index++) {
            char digit = value.charAt(index);
            if (!(digit >= '0' && digit <= '9' || digit >= 'a' && digit <= 'z')) return false;
        }
        return true;
    }

    /** A conservative Parcel row allowance; each page reserves another 4 KiB. */
    public static int rowBytes(String id, String title, String snippet) {
        return rowBytes(id, title, snippet, java.util.List.of());
    }

    public static int rowBytes(String id, String title, String snippet, java.util.List<String> tags) {
        int bytes = 288 + 2 * (id.length() + title.length() + snippet.length());
        for (String tag : tags) bytes += 24 + 2 * tag.length();
        return bytes;
    }
}
