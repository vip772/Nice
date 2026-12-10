package com.tencent.mm.boot;

/** Synthetic Boot metadata; no installed host package or live loader is inspected. */
public final class BuildConfig {
    public static String CLIENT_VERSION_ARM64;
    public static String CLIENT_VERSION;
    public static Long CLIENT_VERSION_INT;
    private static String CLIENTVERSION;

    private BuildConfig() {}

    public static void set(String arm64, String normal, Long numeric, String legacy) {
        CLIENT_VERSION_ARM64 = arm64;
        CLIENT_VERSION = normal;
        CLIENT_VERSION_INT = numeric;
        CLIENTVERSION = legacy;
    }
}
