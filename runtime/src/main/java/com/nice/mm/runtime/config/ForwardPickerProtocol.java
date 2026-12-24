package com.nice.mm.runtime.config;

/** Ephemeral N-forward picker wire limits, distinct from contact directory capacity. */
public final class ForwardPickerProtocol {
    public static final int MAX_SELECTION = 256;
    public static final int MAX_PAGE_ITEMS = 64;
    public static final int MAX_PAGE_BYTES = 128 * 1024;
    public static final int PAGE_OVERHEAD_BYTES = 16 * 1024;
    public static final int DISMISS = 0;
    public static final int PAGE = 1;
    public static final int SELECT = 2;
    public static final int REPLACE = 3;
    public static final int VOICE_PREVIEW = 4;
    public static final int VOICE_SEND = 5;
    public static final int VOICE_STATE = 6;
    // Action 7 is the existing edit receipt; preserve all published action values.
    public static final String EXTRA_PLAYBACK_WINDOW = "playbackWindow";
    public static final int SAVE_PLAYBACK = 8;
    public static final int FORWARD_PLAYBACK = 9;
    public static final int FLOAT_PLAYBACK = 10;
    public static final String FLOAT_CONTROL = "floatControl";
    // Private Messenger pair for one detached preview. No message identity or audio crosses it.
    public static final long FLOAT_TIMEOUT_MS = 3000L;
    public static final int FLOAT_ATTACH = 11;
    public static final int FLOAT_TOGGLE = 12;
    public static final int FLOAT_SEEK = 13;
    public static final int FLOAT_PAUSE = 14;
    public static final int FLOAT_STATE = 15;
    public static final int FLOAT_CLOSE = 16;
    public static final int KIND_VOICE = 4;

    private ForwardPickerProtocol() { }

    public static int rowBytes(String title, String subtitle, String avatar) {
        return ContactDirectoryProtocol.parcelRowBytes(subtitle, title, avatar);
    }
}
