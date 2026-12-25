package com.nice.mm.runtime;

import android.app.Activity;
import android.app.Application;
import android.content.ContentResolver;
import android.os.Handler;
import android.os.Looper;
import com.nice.mm.core.feature.FakeVoiceDurationSettings;
import com.nice.mm.core.feature.QuickSettingsSettings;
import com.nice.mm.core.feature.VoicePanelSettings;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.runtime.host.voice.VoicePanelRuntime;
import com.nice.mm.core.host.HostProfile;
import java.util.List;
import static com.nice.mm.runtime.DatabaseStartupChecks.check;

/** Real host runtime/recovery, with per-context grants and provider readiness controlled by Android doubles. */
public final class ConfigurationStartupChecks {
    private static final List<Long> DELAYS = List.of(250L, 500L, 1000L, 2000L, 4000L);

    private static final class Case implements AutoCloseable {
        final Application app = new Application();
        final ContentResolver resolver = new ContentResolver();
        final HostRuntime runtime;
        boolean closed;
        Case(int uid) {
            DatabaseStartupChecks.reset();
            app.uid = uid;
            android.os.Process.uid = uid;
            app.resolver = resolver;
            resolver.requireGrant = true;
            resolver.configuration = DatabaseStartupChecks.config(false, true);
            runtime = new HostRuntime(app, new io.github.libxposed.api.XposedInterface());
        }
        void start() throws Exception { Looper.onMain(runtime::start); flush(); }
        void flush() throws Exception { DatabaseStartupChecks.flush(runtime); }
        void resume() throws Exception {
            Looper.onMain(() -> app.listener.onActivityResumed(new Activity())); flush();
        }
        void tick(long delay) throws Exception { Handler.advance(delay); flush(); }
        void changed() throws Exception { resolver.observer.onChange(false); flush(); }
        com.nice.mm.core.feature.FeatureRegistry features() throws Exception {
            return (com.nice.mm.core.feature.FeatureRegistry) DatabaseStartupChecks.field(runtime, "features");
        }
        void loaded() {
            String id = RuntimeFeatures.HEALTHY;
            check(RuntimeFeatures.successes(id) == 1 && RuntimeFeatures.attempts(id) == 1,
                    "cold configuration enables the saved feature once without opening Nice");
            var state = DatabaseStartupChecks.status(app);
            check("ENABLED".equals(state.getString("feature." + id)) && "已加载".equals(state.getString("state")),
                    "runtime status agrees with actual install");
            var loaded = resolver.reports.stream().filter(report -> "loaded".equals(report.getString("event"))).toList();
            check(loaded.size() == 1 && Integer.toString(app.uid).equals(loaded.get(0).getString("uid")),
                    "initial load report keeps the current profile's UID");
            check(app.settingsInstalls == 1 && Handler.onlyExpiry(resolver.license.expires), "one entry, only the license deadline");
            check("ready".equals(state.getString("settingsEntry")), "entry readiness is reported independently of feature state");
        }
        @Override public void close() throws Exception {
            if (closed) return;
            closed = true;
            DatabaseStartupChecks.close(runtime);
            check(app.listener == null && resolver.observer == null, "close unregisters runtime signals");
            check(app.reconnect == null, "close retires the settings bridge");
        }
    }

    private static void coldProvider(int uid) throws Exception {
        try (var c = new Case(uid)) {
            c.resolver.granted = true;
            c.resolver.configFail = true;
            c.start(); c.resume(); // Last native resume has already occurred before the provider becomes ready.
            check(RuntimeFeatures.attempts(RuntimeFeatures.HEALTHY) == 0, "no default activation without a snapshot");
            c.resolver.configFail = false;
            int beforeRetry = c.resolver.snapshots;
            c.tick(250);
            if (RuntimeFeatures.successes(RuntimeFeatures.HEALTHY) == 0) {
                // Negative control: the identical runtime can load the same snapshot via settings.
                var result = new java.util.concurrent.atomic.AtomicInteger(-1);
                Looper.onMain(() -> c.app.reconnect.accept(new android.os.ResultReceiver(null) {
                    @Override protected void onReceiveResult(int code, android.os.Bundle data) { result.set(code); }
                }));
                c.flush();
                check(result.get() == 0 && RuntimeFeatures.successes(RuntimeFeatures.HEALTHY) == 1,
                        "negative control must recover through the real runtime's settings callback");
                throw new AssertionError("regression: cold config stayed inactive until the settings callback");
            }
            c.loaded();
            check(c.app.broadcasts == 0 && c.resolver.snapshots == beforeRetry + 1,
                    "visible grant: one snapshot per recovery, no repeated broadcast");
            int snapshots = c.resolver.snapshots;
            c.tick(100_000);
            check(c.resolver.snapshots == snapshots, "healthy process does no idle config reads");
        }
    }

    private static void transientGrant(int uid) throws Exception {
        try (var c = new Case(uid)) {
            c.app.allowGrant = false;
            c.start(); c.resume();
            check(!c.resolver.granted && c.resolver.snapshots == 0 && c.app.settingsInstalls == 1,
                    "denied grant never reads config and leaves one recovery entry");
            c.app.allowGrant = true;
            c.tick(250);
            c.loaded();
        }
    }

    private static void lateReplyAndClose() throws Exception {
        try (var c = new Case(10123)) {
            c.app.deferGrant = true;
            c.start(); c.resume(); c.tick(250);
            check(c.app.broadcasts == 1 && c.app.pendingGrant != null, "outstanding ordered grant is not duplicated");
            var reply = new java.util.concurrent.atomic.AtomicInteger(-1);
            var replies = new java.util.concurrent.atomic.AtomicInteger();
            Looper.onMain(() -> c.app.reconnect.accept(new android.os.ResultReceiver(null) {
                @Override protected void onReceiveResult(int code, android.os.Bundle data) {
                    reply.set(code); replies.incrementAndGet();
                }
            }));
            c.flush();
            check(reply.get() == -1, "a concurrent settings retry waits for its in-flight grant result");
            c.resolver.granted = true; // Android grant becomes visible before the result reaches the host.
            c.app.pendingGrant.run(); c.flush();
            c.loaded();
            check(reply.get() == 0 && replies.get() == 1,
                    "coalesced settings retry completes successfully exactly once after the grant");
            int snapshots = c.resolver.snapshots;
            c.app.pendingGrant.run(); c.flush();
            check(c.resolver.snapshots == snapshots && c.app.settingsInstalls == 1,
                    "both late completion paths cannot reapply a successful cold snapshot");
        }
        try (var c = new Case(10123)) {
            c.app.deferGrant = true;
            c.start(); c.resume(); c.tick(250);
            var reply = new java.util.concurrent.atomic.AtomicInteger(-1);
            var replies = new java.util.concurrent.atomic.AtomicInteger();
            Looper.onMain(() -> c.app.reconnect.accept(new android.os.ResultReceiver(null) {
                @Override protected void onReceiveResult(int code, android.os.Bundle data) {
                    reply.set(code); replies.incrementAndGet();
                }
            }));
            c.flush();
            c.close();
            check(reply.get() == 1 && replies.get() == 1,
                    "close fails a waiting settings callback exactly once without waiting for the broadcast");
            c.app.pendingGrant.run();
            check(reply.get() == 1 && replies.get() == 1,
                    "late grant callbacks cannot complete a retired settings session twice");
        }
        try (var c = new Case(10123)) {
            c.app.deferGrant = true;
            c.start();
            var granted = c.app.pendingGrant;
            var retry = Handler.captured();
            c.close(); granted.run(); Looper.onMain(retry); Handler.advance(100_000);
            check(c.app.settingsInstalls == 1 && c.resolver.snapshots == 0 && Handler.pending() == 0
                            && c.app.reconnect == null,
                    "native entry is available before grant, and late grant after close cannot reopen runtime");
        }
    }

    private static void hardDenialStops() throws Exception {
        try (var c = new Case(9910123)) {
            c.app.allowGrant = false;
            c.start();
            for (long delay : DELAYS) {
                check(Handler.pending() == 1 && Handler.nextDelay() == delay, "expected one bounded retry");
                c.tick(delay);
            }
            check(c.app.broadcasts == 6 && c.resolver.snapshots == 0 && Handler.maximum == 1,
                    "hard denial makes one initial plus five bounded requests with no privileged fallback");
            c.tick(100_000);
            check(Handler.pending() == 0 && c.app.broadcasts == 6, "exhaustion leaves no polling");
            c.app.allowGrant = true;
            c.resume(); c.loaded();
        }
    }

    private static void existingGrantFastPath() throws Exception {
        try (var c = new Case(10123)) {
            c.resolver.granted = true;
            c.start(); c.loaded();
            check(c.app.broadcasts == 0 && c.resolver.snapshots == 1, "healthy existing grant uses one snapshot and no grant broadcast");
        }
    }

    private static void orderedCompletion() throws Exception {
        try (var c = new Case(9910123)) {
            c.app.orderedOnly = true;
            c.start(); c.loaded();
            check(c.app.broadcasts == 1 && c.resolver.snapshots == 1,
                    "ordered completion loads once when the explicit result is missing");
        }
    }

    private static void independentDependencyWindow() throws Exception {
        try (var c = new Case(10123)) {
            c.resolver.granted = true;
            c.resolver.configuration = DatabaseStartupChecks.config(true, true);
            c.resolver.configFail = true;
            c.start();
            for (long delay : DELAYS.subList(0, DELAYS.size() - 1)) c.tick(delay);
            c.resolver.configFail = false;
            c.tick(DELAYS.get(DELAYS.size() - 1));
            check(RuntimeFeatures.successes(RuntimeFeatures.HEALTHY) == 1 &&
                    "WAITING".equals(DatabaseStartupChecks.status(c.app).getString("feature." + RuntimeFeatures.DATABASE)),
                    "last configuration retry loads independent feature and reports cold database WAITING");
            check(Handler.pending() == 2 && Handler.nextDelay() == 250,
                    "configuration exhaustion must not consume the database's wait window");
            gp0.j1.ready();
            c.tick(250);
            check(RuntimeFeatures.successes(RuntimeFeatures.DATABASE) == 1 && Handler.onlyExpiry(c.resolver.license.expires),
                    "database becomes usable on its own retry without user interaction");
            c.loaded();
        }
    }

    private static void permissionCheckFailure() throws Exception {
        try (var c = new Case(10123)) {
            c.app.grantCheckFailed = true;
            c.start(); c.loaded();
            check(c.app.broadcasts == 1, "failed cached-grant check still takes the fixed-host handshake");
        }
    }

    private static void settingsRecovery8080(int uid, boolean shortcut, boolean missingToolbar) throws Exception {
        try (var c = new Case(uid)) {
            c.app.profile = HostProfile.V8080_3220;
            // Both published profiles now support the toolbar. Keep an explicit missing-capability control.
            if (missingToolbar) ((RuntimeServices)DatabaseStartupChecks.field(c.runtime, "services")).missingCapability =
                    HostCapability.CHAT_TOOLBAR;
            c.resolver.configuration = DatabaseStartupChecks.config(false, false);
            if (!shortcut) c.resolver.configuration.put(QuickSettingsSettings.ENABLED.id(), false);
            c.resolver.configuration.put(VoicePanelSettings.ENABLED.id(), true);
            c.resolver.configuration.put(FakeVoiceDurationSettings.ENABLED.id(), true);
            c.resolver.configuration.put(FakeVoiceDurationSettings.SECONDS.id(), 17);
            c.resolver.granted = true;
            c.resolver.configFail = true;
            c.start();
            check(c.app.reconnect != null && c.app.settingsInstalls == 1, "cold provider leaves one native entry");
            check(RuntimeFeatures.attempts(QuickSettingsSettings.ID) == 0, "no shortcut before the snapshot");
            c.resolver.configFail = false;
            var result = new java.util.concurrent.atomic.AtomicInteger(-1);
            Looper.onMain(() -> c.app.reconnect.accept(new android.os.ResultReceiver(null) {
                @Override protected void onReceiveResult(int code, android.os.Bundle data) { result.set(code); }
            }));
            c.flush();
            var report = DatabaseStartupChecks.status(c.app);
            check(result.get() == 0 && c.app.settingsInstalls == 1 && Handler.onlyExpiry(c.resolver.license.expires),
                    "native reconnect loads configuration once without reinstalling the entry");
            check((shortcut ? "ENABLED" : "DISABLED").equals(report.getString("feature.quick_settings"))
                    && RuntimeFeatures.successes(QuickSettingsSettings.ID) == (shortcut ? 1 : 0), "saved shortcut independent of root");
            check((missingToolbar ? "UNSUPPORTED" : "ENABLED").equals(report.getString("feature.chat_toolbar")) &&
                    (missingToolbar ? "部分功能未适配" : "已加载").equals(report.getString("state")),
                    "toolbar status follows the supplied capabilities alongside a working settings bridge");
            check(RuntimeFeatures.successes(VoicePanelSettings.ID) == 1 &&
                    RuntimeFeatures.successes(FakeVoiceDurationSettings.ID) == 1 &&
                    Boolean.TRUE.equals(VoicePanelRuntime.last.get(FakeVoiceDurationSettings.ENABLED.id())) &&
                    Integer.valueOf(17).equals(VoicePanelRuntime.last.get(FakeVoiceDurationSettings.SECONDS.id())),
                    "reconnected panel receives the saved duration even with an unrelated capability missing");
            int snapshots = c.resolver.snapshots;
            c.resume(); c.tick(100_000);
            check(c.resolver.snapshots == snapshots && c.app.settingsInstalls == 1, "no idle reload or duplicate entry");
        }
    }

    private static void providerRecovery(int uid, boolean initiallyVisible, boolean shortcut) throws Exception {
        try (var c = new Case(uid)) {
            c.app.profile = HostProfile.V8080_3220;
            c.app.allowGrant = false;
            c.resolver.providerVisible = initiallyVisible;
            c.resolver.configuration = DatabaseStartupChecks.config(false, false);
            c.resolver.configuration.put(QuickSettingsSettings.ENABLED.id(), shortcut);
            c.start();
            if (!initiallyVisible) {
                check(c.app.settingsInstalls == 1 && c.resolver.snapshots == 0 && c.app.broadcasts == 1,
                        "both transports unavailable leave only the ordinary settings entrance");
                check(RuntimeFeatures.attempts(QuickSettingsSettings.ID) == 0, "do not assume a saved shortcut preference");
                c.resolver.providerVisible = true;
                c.tick(250);
            }
            check(c.app.broadcasts == (initiallyVisible ? 0 : 1) && c.resolver.granted,
                    "visible provider connects without another broadcast");
            var state = DatabaseStartupChecks.status(c.app);
            check(c.app.settingsInstalls == 1 && c.resolver.snapshots == 1 && "ready".equals(state.getString("settingsEntry")),
                    "one snapshot and one native installation");
            check((shortcut ? "ENABLED" : "DISABLED").equals(state.getString("feature.quick_settings"))
                    && RuntimeFeatures.successes(QuickSettingsSettings.ID) == (shortcut ? 1 : 0), "shortcut follows snapshot");
            c.resume(); c.tick(100_000);
            check(c.resolver.connectionCalls == (initiallyVisible ? 1 : 2) && c.resolver.snapshots == 1,
                    "no polling or duplicates after recovery");
        }
    }
    private static void runningOutage() throws Exception {
        try (var c = new Case(10123)) {
            c.resolver.granted = true;
            c.start(); c.loaded();
            var registry = c.features();
            var id = RuntimeFeatures.HEALTHY;
            c.resolver.license.transportFailure = true;
            c.changed();
            check(!registry.authorized() && registry.fullyStopped(), "an unreadable license stops the running generation");
            c.resolver.license.transportFailure = false;
            c.tick(250);
            check(registry.authorized() && "ENABLED".equals(registry.states().get(id)),
                    "a running disconnect must recover without opening settings or resuming an activity");
            check(RuntimeFeatures.successes(id) == 2 && RuntimeFeatures.releases.get(id) == 1,
                    "exactly one new generation replaces the released one");
            check(c.app.settingsInstalls == 1 && Handler.onlyExpiry(c.resolver.license.expires),
                    "recovery leaves only the original settings entry and the new license deadline");
            c.resolver.configFail = true;
            c.changed();
            int snapshots = c.resolver.snapshots;
            for (long delay : DELAYS) {
                check(!registry.authorized() && registry.fullyStopped() && Handler.pending() == 1
                        && Handler.nextDelay() == delay, "a persistent snapshot outage has one bounded window");
                c.tick(delay);
            }
            c.tick(60_000);
            check(Handler.pending() == 0 && c.resolver.snapshots == snapshots + DELAYS.size()
                    && c.app.broadcasts == 0, "no polling or redundant grant after exhaustion");
            c.resume();
            check(Handler.pending() == 1 && Handler.nextDelay() == 250, "resume reopens an exhausted window");
            c.resolver.configFail = false;
            c.tick(250);
            check(registry.authorized() && RuntimeFeatures.successes(id) == 3 && RuntimeFeatures.releases.get(id) == 2
                    && Handler.onlyExpiry(c.resolver.license.expires), "second outage restores only one generation");
            var status = DatabaseStartupChecks.status(c.app);
            check("已加载".equals(status.getString("state")) && "ENABLED".equals(status.getString("feature." + id))
                    && "state".equals(status.getString("event")) && Integer.toString(c.app.uid).equals(status.getString("uid")),
                    "recovery republishes metadata and actual feature health, not a second load event");
        }
    }
    private static void reportingOnly() throws Exception {
        try (var c = new Case(9910123)) {
            c.resolver.granted = true;
            c.resolver.reportFail = true;
            c.start();
            int reads = c.resolver.license.reads, snapshots = c.resolver.snapshots;
            check(c.features().authorized() && c.resolver.reports.isEmpty(), "report failure does not stop activation");
            c.resolver.license.transportFailure = true;
            c.resume();
            check(c.features().authorized() && c.resolver.license.reads == reads && c.resolver.snapshots == snapshots,
                    "report-only resume must not refresh configuration or license");
            c.resolver.reportFail = false;
            c.resume(); c.loaded();
            check(c.resolver.license.reads == reads && c.resolver.snapshots == snapshots,
                    "metadata is repaired without another business read");
        }
    }
    private static void licenseLifecycle() throws Exception {
        try (Case c = new Case(10123)) {
            c.resolver.granted = true;
            var license = c.resolver.license;
            license.expires = 0;
            c.start();
            var features = (com.nice.mm.core.feature.FeatureRegistry) DatabaseStartupChecks.field(c.runtime, "features");
            String id = RuntimeFeatures.HEALTHY;
            check(!features.authorized() && c.resolver.snapshots == 0 && c.app.settingsInstalls == 1,
                    "unlicensed host still exposes the settings entrance only");
            c.tick(10_000);
            check(license.reads == 1 && Handler.pending() == 0 && c.resolver.observer != null, "wait on observer without polling");
            license.expires = Handler.now + 100;
            c.resolver.observer.onChange(false); c.flush();
            check("ENABLED".equals(features.states().get(id)) && Handler.onlyExpiry(license.expires), "activation installs");
            Runnable old = Handler.captured();
            license.expires += 200;
            c.resolver.observer.onChange(false); c.flush();
            int reads = license.reads;
            Looper.onMain(old); c.flush();
            check(features.authorized() && license.reads == reads && Handler.onlyExpiry(license.expires), "late expiry ignores renewal");
            android.os.SystemClock.sleep += 120;
            c.resume();
            check(license.reads == reads && Handler.onlyExpiry(license.expires) && Handler.nextDelay() == 180,
                    "partial sleep adjusts the delay without IPC");
            c.tick(180);
            check(!features.authorized() && "DISABLED".equals(features.states().get(id)) && Handler.pending() == 0,
                    "exact expiry closes registered generation");
            license.expires += 100;
            c.resolver.observer.onChange(false); c.flush();
            check(features.authorized() && RuntimeFeatures.successes(id) == 2, "reissue after expiry reinstalls once");
            android.os.SystemClock.sleep += 150;
            check(!features.authorized(), "elapsed time closes gate while handler uptime is paused");
            c.resume();
            check("DISABLED".equals(features.states().get(id)) && Handler.pending() == 0, "resume cleans up after deep sleep");
            license.expires = android.os.SystemClock.elapsedRealtime() + 1000;
            c.resolver.observer.onChange(false); c.flush();
            license.unavailable = true;
            c.resolver.observer.onChange(false); c.flush();
            check(!features.authorized() && Handler.pending() == 1 && Handler.nextDelay() == 250,
                    "provider failure replaces expiry with a single retry, gate remains shut");
            license.unavailable = false; c.resume();
            check(features.authorized() && "ENABLED".equals(features.states().get(id)) && c.app.settingsInstalls == 1,
                    "IPC recovers without reinstalling the settings entrance");
            Runnable stale = Handler.captured();
            // LicenseAuthority adds one to both wall-clock timestamps.
            license.expires = com.nice.mm.core.license.OfflineLicenseVerifier.PERMANENT_EXPIRY - 1;
            c.resolver.observer.onChange(false); c.flush();
            reads = license.reads;
            android.os.SystemClock.sleep += 2000;
            Looper.onMain(stale); c.flush(); c.resume();
            check(features.authorized() && Handler.pending() == 0 && license.reads == reads,
                    "permanent replaces timer and ignores stale expiry and resume");
            license.unavailable = true;
            c.resolver.observer.onChange(false); c.flush();
            check(!features.authorized() && Handler.pending() == 1 && Handler.nextDelay() == 250,
                    "IPC failure clears permanent grant and starts one recovery window");
            license.unavailable = false; c.resume();
            check(features.authorized() && Handler.pending() == 0, "permanent recovery has no timer");
            license.expires = android.os.SystemClock.elapsedRealtime() + 50;
            c.resolver.observer.onChange(false); c.flush();
            check(features.authorized() && Handler.onlyExpiry(license.expires), "finite after permanent arms once");
            c.tick(50);
            check(!features.authorized() && Handler.pending() == 0, "replacement finite license expires");
        }
        System.out.println("PASS HostRuntime license denial, activation, renewal, late callback, expiry, deep sleep, IPC recovery, permanent transitions");
    }

    public static void main(String[] args) throws Exception {
        reportingOnly(); runningOutage(); licenseLifecycle();
        int rounds = Integer.parseInt(args[0]);
        for (int round = 0; round < rounds; round++) {
            int uid = round % 2 == 0 ? 10123 : 9910123;
            coldProvider(uid);
            transientGrant(uid);
            for (boolean shortcut : new boolean[]{false, true}) {
                providerRecovery(uid, true, shortcut);
                providerRecovery(uid, false, shortcut);
            }
            for (boolean missing : new boolean[]{false, true}) {
                settingsRecovery8080(uid, true, missing);
                settingsRecovery8080(uid, false, missing);
            }
        }
        System.out.println("PASS " + (rounds * 2) + " cold provider/grant rounds across distinct profile fixtures without a settings callback");
        System.out.println("PASS " + (rounds * 4) + " 8080 cold settings reconnects with panel duration and toolbar capability isolation");
        System.out.println("PASS " + (rounds * 4) + " visible and recovering provider cases with broadcast denied and saved shortcut on/off");
        lateReplyAndClose(); hardDenialStops(); existingGrantFastPath(); permissionCheckFailure(); orderedCompletion();
        independentDependencyWindow();
        System.out.println("PASS bounded cold configuration recovery, one-shot grant/late disposal, ordered fallback and independent database wait window");
    }
}
