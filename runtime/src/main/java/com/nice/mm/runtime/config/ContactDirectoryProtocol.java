package com.nice.mm.runtime.config;

/** Shared limits for the read-only settings directory; no persistent user configuration. */
public final class ContactDirectoryProtocol {
    public static final int VERSION = 1;
    public static final int REQUEST = 20;
    public static final String NOTIFICATION_SCOPE = "custom_notification";
    public static final int NOTIFICATION_VERSION = 3;
    public static final int LEGACY_NOTIFICATION_VERSION = 2;
    /** Variable-length row-major label names, with one canonical decimal count per row. */
    public static final String LABELS = "labels";
    public static final String LABEL_COUNTS = "labelCounts";
    public static final int MAX_LABELS = 512;
    public static final int MAX_LABEL_NAME_CHARS = 128;
    public static final int MAX_LABEL_IDS_CHARS = 4096;
    /** Notification-only, row-major aliases padded to MAX_SEARCH_ALIASES slots per contact. */
    public static final String SEARCH_ALIASES = "searchAliases";
    public static final String OFFICIALS = "officials";
    public static final int MAX_SEARCH_ALIASES = 3;
    public static final int MAX_ALIAS_CHARS = 256;
    public static final int OK = 0;
    public static final int FAILED = 1;
    public static final int ACCOUNT_CHANGED = 2;
    /** Optional failure-only metadata. Values are fixed stages, never host text or user data. */
    public static final String FAILURE_STAGE = "failureStage";
    public static final int STAGE_QUERY = 1;
    public static final int STAGE_ACCOUNT = 2;
    public static final int STAGE_BUSY = 3;
    public static final int STAGE_RESPONSE = 4;
    public static final int MAX_PAGE_ITEMS = 128;
    public static final int MAX_PAGE_BYTES = 128 * 1024;
    public static final int MAX_CONTACTS = 20_000;
    public static final int MAX_ID_CHARS = 512;
    public static final int MAX_NAME_CHARS = 256;
    public static final int MAX_AVATAR_CHARS = 4096;
    public static final int MAX_TOTAL_CHARS = 2 * 1024 * 1024;

    private ContactDirectoryProtocol() { }

    public static boolean validAccount(String account) {
        return account != null && !account.isBlank() && account.length() <= MAX_ID_CHARS;
    }

    public static int version(String scope) {
        return NOTIFICATION_SCOPE.equals(scope) ? NOTIFICATION_VERSION : VERSION;
    }

    /** Search metadata never substitutes for the visible label or the saved raw identity. */
    public static java.util.ArrayList<String> searchAliases(String... values) {
        var aliases = new java.util.ArrayList<String>();
        for (String value : values) {
            if (value == null) continue;
            int end = Math.min(value.length(), MAX_ALIAS_CHARS);
            if (end < value.length() && Character.isHighSurrogate(value.charAt(end - 1))) end--;
            String alias = value.substring(0, end);
            // Optional search text is not an identity. Bounding can turn a nonblank raw
            // nickname into whitespace; malformed native text must not poison its page.
            if (!hasSearchText(alias) || !validSearchAlias(alias)) continue;
            if (!aliases.contains(alias)) {
                if (aliases.size() == MAX_SEARCH_ALIASES) throw new IllegalArgumentException("Contact alias capacity");
                aliases.add(alias);
            }
        }
        return aliases;
    }

    /** Match the Kotlin cache/member decoder's Unicode whitespace rules, including nonbreaking spaces. */
    private static boolean hasSearchText(String value) {
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (!Character.isWhitespace(character) && !Character.isSpaceChar(character)) return true;
        }
        return false;
    }

    /** Empty strings are legal only as padding in the flattened contact wire format. */
    public static boolean validSearchAlias(String value) {
        if (value == null || value.length() > MAX_ALIAS_CHARS) return false;
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (character == 0) return false;
            if (Character.isHighSurrogate(character)) {
                if (++index >= value.length() || !Character.isLowSurrogate(value.charAt(index))) return false;
            } else if (Character.isLowSurrogate(character)) return false;
        }
        return true;
    }

    /** Includes conservative per-row Parcel overhead; the Bundle reserves another 4 KiB. */
    public static int parcelRowBytes(String id, String name, String avatar) {
        return 64 + 2 * (id.length() + name.length() + avatar.length());
    }

    public static boolean validLabel(String value) {
        return value != null && !value.isBlank() && value.length() <= MAX_LABEL_NAME_CHARS && validSearchAlias(value);
    }

    public static int notificationRowBytes(String id, String name, String avatar, java.util.List<String> aliases) {
        return notificationRowBytes(id, name, avatar, aliases, java.util.List.of());
    }

    public static int notificationRowBytes(String id, String name, String avatar, java.util.List<String> aliases,
                                           java.util.List<String> labels) {
        // Alias padding, official marker, label count and each variable-length label string.
        return parcelRowBytes(id, name, avatar) + 160 + 2 * aliases.stream().mapToInt(String::length).sum()
                + labels.stream().mapToInt(label -> 24 + 2 * label.length()).sum();
    }
}
