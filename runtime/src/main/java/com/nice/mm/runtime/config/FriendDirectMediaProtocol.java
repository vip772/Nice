package com.nice.mm.runtime.config;

/** Wire contract for the one-shot FriendDirect image/video picker. */
public final class FriendDirectMediaProtocol {
    public static final String EXTRA_REPLY = "com.nice.mm.FRIEND_DIRECT_MEDIA_REPLY";
    public static final String EXTRA_KIND = "com.nice.mm.FRIEND_DIRECT_MEDIA_KIND";

    public static final int IMAGE = 1;
    public static final int VIDEO = 2;

    public static final int READY = 1;
    public static final int SELECTED = 2;
    public static final int CANCELLED = 3;
    public static final int FAILED = 4;
    public static final int DISMISS = 5;

    private FriendDirectMediaProtocol() { }
}
