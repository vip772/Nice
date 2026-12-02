package com.nice.mm.core.realtail;

import java.util.Locale;

/** pl/dev group-chat rules. Lengths and the displayed final character use UTF-16 units. */
public final class GroupRealNameTailRules {
    public static final int MAX_MEMBER_LENGTH = 80;
    public static final int MAX_NAME_LENGTH = 64;
    // Native room identifiers are short. Cap the input retained in each scheduler state.
    public static final int MAX_ROOM_LENGTH = 160;

    private GroupRealNameTailRules() {}

    /** Kotlin trim semantics, including Unicode space characters such as NBSP. */
    public static String trim(String value) {
        if (value == null) return "";
        int first = 0;
        int last = value.length();
        while (first < last && isSpace(value.charAt(first))) first++;
        while (last > first && isSpace(value.charAt(last - 1))) last--;
        return value.substring(first, last);
    }

    private static boolean isSpace(char value) {
        return Character.isWhitespace(value) || Character.isSpaceChar(value);
    }

    public static boolean isValidWxid(String raw) {
        String value = trim(raw);
        if (value.length() < 3 || value.length() > MAX_MEMBER_LENGTH) return false;
        if (value.endsWith("@chatroom") || value.endsWith("@im.chatroom")) return false;
        if (value.endsWith("@openim")) {
            String member = value.substring(0, value.length() - "@openim".length());
            return !member.isEmpty() && allowedId(member);
        }
        if (!allowedId(value) || isLongHex(value)) return false;
        boolean letter = false;
        for (int i = 0; i < value.length(); i++) {
            char item = value.charAt(i);
            if (item >= 'a' && item <= 'z' || item >= 'A' && item <= 'Z') letter = true;
        }
        return letter;
    }

    public static boolean isSupportedQueryId(String raw) {
        String value = trim(raw);
        return isValidWxid(value) && !value.toLowerCase(Locale.ROOT).endsWith("@openim");
    }

    private static boolean allowedId(String value) {
        for (int i = 0; i < value.length(); i++) {
            char item = value.charAt(i);
            if (!(item >= 'a' && item <= 'z' || item >= 'A' && item <= 'Z'
                    || item >= '0' && item <= '9' || item == '_' || item == '-' || item == '.'))
                return false;
        }
        return true;
    }

    public static boolean isRoom(String raw) {
        String value = trim(raw);
        return value.length() <= MAX_ROOM_LENGTH
                && (value.endsWith("@chatroom") || value.endsWith("@im.chatroom"));
    }

    public static String normalizeMaskedName(String raw) {
        String value = trim(raw);
        if (value.isEmpty() || value.length() > MAX_NAME_LENGTH) return "";
        boolean digits = true;
        for (int i = 0; i < value.length(); i++) {
            char item = value.charAt(i);
            if (item == '@' || item == '\n' || item == '\r') return "";
            if (item < '0' || item > '9') digits = false;
        }
        if (digits || isLongHex(value)) return "";
        if (value.regionMatches(true, 0, "http://", 0, 7)
                || value.regionMatches(true, 0, "https://", 0, 8)
                || value.regionMatches(true, 0, "wxid_", 0, 5)) return "";
        return value;
    }

    private static boolean isLongHex(String value) {
        if (value.length() < 24 || value.length() > 64) return false;
        for (int i = 0; i < value.length(); i++) {
            char item = value.charAt(i);
            if (!(item >= '0' && item <= '9' || item >= 'a' && item <= 'f'
                    || item >= 'A' && item <= 'F')) return false;
        }
        return true;
    }

    public static boolean isLegacySingleTail(String value) {
        return value != null && value.length() == 1 && value.charAt(0) != '*';
    }

    public static String cleanPrefix(String value) {
        return cleanText(value, 8);
    }

    public static String cleanLabel(String value) {
        return cleanText(value, 12);
    }

    private static String cleanText(String raw, int limit) {
        String value = trim(raw).replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
        return value.substring(0, Math.min(value.length(), limit));
    }

    public static String displayTail(String masked, boolean prefixEnabled, String rawPrefix) {
        String value = normalizeMaskedName(masked);
        if (value.isEmpty()) return "";
        if (!prefixEnabled) return value;
        String prefix = cleanPrefix(rawPrefix);
        return prefix.isEmpty() ? value : prefix + value.substring(value.length() - 1);
    }
}
