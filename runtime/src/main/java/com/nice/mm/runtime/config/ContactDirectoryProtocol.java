package com.nice.mm.runtime.config;

/** Shared limits for the read-only settings directory; no persistent user configuration. */
public final class ContactDirectoryProtocol {
    public static final int VERSION = 1;
    public static final int REQUEST = 20;
    public static final int OK = 0;
    public static final int FAILED = 1;
    public static final int ACCOUNT_CHANGED = 2;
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

    /** Includes conservative per-row Parcel overhead; the Bundle reserves another 4 KiB. */
    public static int parcelRowBytes(String id, String name, String avatar) {
        return 64 + 2 * (id.length() + name.length() + avatar.length());
    }
}
