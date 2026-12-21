package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureStatus;
import com.nice.mm.core.host.HostCapability;
import java.util.EnumSet;
import java.util.function.Consumer;

/** Per main runtime. Control worker events plus terminal bootstrap failures. No host content. */
final class HostEntryProbe {
    enum Event {
        START, SIGNALS_FAILED, START_FAILED, IDENTITY, IDENTITY_REJECTED, FIRST_CURRENT, RETIRED,
        SETTINGS_READY, SETTINGS_UNSUPPORTED, SETTINGS_WAITING, SETTINGS_FAILED, PREPARE_FAILED, INSTALL_FAILED,
        GRANT_PRESENT, GRANT_REQUEST, GRANT_OK, GRANT_FAILED, GRANT_CHECK_FAILED,
        OBSERVER_FAILED, SNAPSHOT_FAILED, DECODE_FAILED, APPLY_FAILED, SNAPSHOT_OK,
        CONFIG_READY, CONFIG_RECOVERED, REPORT_FAILED, REPORT_OK, REPORT_RECOVERED, QUICK_UNSUPPORTED, QUICK_FAILED,
        QUICK_ENABLED, QUICK_DISABLED, QUICK_WAITING, BRIDGE_AVAILABLE
    }
    private static final int MAX_LINE = 1024;
    private final long start;
    private final Consumer<String> output;
    private final EnumSet<Event> sent;
    final Consumer<String> identity;

    HostEntryProbe(long start, Consumer<String> output) {
        this.start = start;
        this.output = output;
        sent = output == null ? null : EnumSet.noneOf(Event.class);
        identity = output == null ? null : detail -> once(detail.contains(" reject=")
                ? Event.IDENTITY_REJECTED : Event.IDENTITY, detail);
    }

    void once(Event event, String detail) {
        if (sent == null || !sent.add(event)) return;
        try {
            String line = "NiceEntryDiag v=1 start_ns=" + start + " at_ns="
                    + android.os.SystemClock.elapsedRealtimeNanos() + " event=" + event.name() + " " + detail;
            output.accept(line.length() > MAX_LINE ? line.substring(0, MAX_LINE) : line);
        } catch (RuntimeException | LinkageError ignored) {
            // No retries or error-report recursion when the framework logger is unavailable.
        }
    }

    void failure(Event event, Throwable failure) {
        if (sent == null || sent.contains(event)) return;
        once(event, "type=" + failure.getClass().getSimpleName());
    }

    void reportAccepted() {
        if (sent == null) return;
        once(Event.REPORT_OK, "provider=accepted");
        if (sent.contains(Event.REPORT_FAILED)) once(Event.REPORT_RECOVERED, "provider=accepted");
    }

    void state(String entry, boolean bridge, FeatureStatus shortcut) {
        if (sent == null) return;
        switch (entry) {
            case "ready" -> once(Event.SETTINGS_READY, "native=ready");
            case "unsupported" -> once(Event.SETTINGS_UNSUPPORTED, "native=unsupported");
            case "waiting" -> once(Event.SETTINGS_WAITING, "native=waiting");
            case "failed" -> once(Event.SETTINGS_FAILED, "native=failed");
            default -> { } // Retirement is recorded where it happens, with the triggering check.
        }
        if (bridge) once(Event.BRIDGE_AVAILABLE, "settings_transport=ready");
        if (shortcut == null) return;
        String quick = shortcut.runtimeState();
        Event event = switch (quick) {
            case "UNSUPPORTED" -> Event.QUICK_UNSUPPORTED;
            case "ENABLED", "PARTIAL" -> Event.QUICK_ENABLED;
            case "FAILED" -> Event.QUICK_FAILED;
            case "DISABLED" -> Event.QUICK_DISABLED;
            case "WAITING" -> Event.QUICK_WAITING;
            default -> null;
        };
        if (event != null && !sent.contains(event))
            once(event, "registry=" + quick + " settings=" + entry + " bridge=" + bridge
                    + " requested=" + shortcut.installationRequested()
                    + " missing_entry=" + shortcut.missingRequired().contains(HostCapability.SETTINGS_ENTRY)
                    + " missing_menu=" + shortcut.missingRequired().contains(HostCapability.QUICK_TERMINATE_MENU));
    }
}
