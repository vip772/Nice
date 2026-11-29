package com.nice.mm.runtime.config;

/** Bounded read-only group-member transport for the custom notification picker. */
public final class CustomNotificationGroupMembersProtocol {
    public static final int VERSION = 2;
    public static final String SEARCH_ALIASES = ContactDirectoryProtocol.SEARCH_ALIASES;
    public static final int MAX_SEARCH_ALIASES = ContactDirectoryProtocol.MAX_SEARCH_ALIASES;
    public static final int MAX_PAGE_BYTES = ContactDirectoryProtocol.MAX_PAGE_BYTES;
    public static final int MAX_PAGE_ITEMS = 128;
    public static final int MAX_GROUP_CHARS = 512;
    public static final int MAX_ID_CHARS = 512;
    public static final int MAX_NAME_CHARS = 256;
    public static final int MAX_SESSION_CHARS = 128;
    public static final int MAX_TOKEN_CHARS = 128;
    public static final int MAX_GROUP_MEMBERS = 1000;
    public static final int MAX_SESSIONS = 4;
    public static final long SESSION_TTL_MILLIS = 30_000L;

    private CustomNotificationGroupMembersProtocol() { }

    public static boolean validGroup(String value) {
        return validIdentity(value, MAX_GROUP_CHARS) &&
                (value.endsWith("@chatroom") && value.length() > "@chatroom".length() ||
                        value.endsWith("@im.chatroom") && value.length() > "@im.chatroom".length());
    }

    public static boolean validMember(String value) {
        return validIdentity(value, MAX_ID_CHARS) && value.indexOf(',') < 0 && value.indexOf('，') < 0 && value.indexOf('；') < 0;
    }

    public static boolean validSession(String value) { return validIdentity(value, MAX_SESSION_CHARS); }

    public static boolean validToken(String value) { return validIdentity(value, MAX_TOKEN_CHARS); }

    private static boolean validIdentity(String value, int maximum) {
        if (value == null || value.isBlank() || value.length() > maximum || !value.equals(value.strip())) return false;
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (Character.isISOControl(character) || character == ';') return false;
            if (Character.isHighSurrogate(character)) {
                if (++index >= value.length() || !Character.isLowSurrogate(value.charAt(index))) return false;
            } else if (Character.isLowSurrogate(character)) return false;
        }
        return true;
    }
}
