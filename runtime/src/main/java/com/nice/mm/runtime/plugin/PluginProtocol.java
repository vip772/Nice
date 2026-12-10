package com.nice.mm.runtime.plugin;

/** Explicit Messenger whitelist; no host object or exception message crosses this protocol. */
public final class PluginProtocol {
    public static final int LOAD = 1, EVENT = 2, STOP = 3, STATUS = 4, TOAST = 5, DRAINED = 6;

    /** A script starts only after the host observes its process binder and acknowledges it. */
    public static final int WORKER = 7, READY = 8;

    public static final int UI = 22, LIST = 1, RUN = 2, UNLOAD = 3, RELOAD = 4, START_SELECTED = 5;
    public static final int DELETE = 6, SHARE = 7, UNWATCH = 8, OPEN_SETTINGS = 9;
    public static final int SETTINGS_UNAVAILABLE = 6; // Result code, not an operation.
    public static final String BROKER = "com.nice.mm.runtime.plugin.PluginBrokerService";
    public static final String OWNER_UID = "com.nice.mm.plugin.OWNER_UID";

    private PluginProtocol() {}

    public static boolean validToken(String token) {
        return token != null && token.matches("[a-f0-9-]{36}");
    }

    static void unlink(android.os.IBinder binder, android.os.IBinder.DeathRecipient recipient) {
        if (recipient == null) return;
        try {
            binder.unlinkToDeath(recipient, 0);
        } catch (java.util.NoSuchElementException ignored) {
            /* Concurrent death already removed it. */
        }
    }
}
