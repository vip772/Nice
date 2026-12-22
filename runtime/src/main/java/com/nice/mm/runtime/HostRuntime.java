package com.nice.mm.runtime;

import android.app.Application;
import android.database.ContentObserver;
import android.os.Build;
import android.os.Bundle;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.lifecycle.ResourceScope;
import com.nice.mm.core.lifecycle.ControlScheduler;
import com.nice.mm.runtime.license.OfflineLicenseExpiry;
import com.nice.mm.runtime.config.ConfigConnectionReceiver;
import com.nice.mm.runtime.config.ConfigStore;
import com.nice.mm.runtime.entry.SettingsEntry;
import com.nice.mm.runtime.HostEntryProbe.Event;
import io.github.libxposed.api.XposedInterface;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** One bounded event-driven control worker. Injection starts runtime without a global toggle. */
public final class HostRuntime implements AutoCloseable {
    private final Application context;
    private final XposedInterface api;
    private final ControlScheduler control;
    private final ResourceScope resources;
    private final FeatureRegistry features;
    private final RuntimeServices services;
    private com.nice.mm.runtime.platform.HostRecoverySignals recoverySignals;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicBoolean started = new AtomicBoolean();
    private final AtomicBoolean cleanupClaimed = new AtomicBoolean();
    private final AtomicBoolean grantInFlight = new AtomicBoolean();
    private final Object grantCompletionLock = new Object();
    private android.os.ResultReceiver pendingGrantCompletion;
    private final AtomicBoolean hostCheckPending = new AtomicBoolean();
    private final com.nice.mm.core.lifecycle.ErrorBudget errorBudget =
            new com.nice.mm.core.lifecycle.ErrorBudget(TimeUnit.SECONDS.toNanos(5));
    private final long startupNanos = System.nanoTime();
    private long configMillis, featureMillis;
    private long version;
    private volatile boolean observing;
    private volatile boolean configurationUnavailable = true;
    private final OfflineLicenseExpiry expiry = new OfflineLicenseExpiry(this::requestRefresh);
    private volatile boolean awaitingInitialConfiguration;
    private SettingsEntry settingsEntry;
    private ResourceScope settingsResources;
    private AutoCloseable settingsScopeLease;
    private boolean settingsEntryRetired;
    private boolean loadedReported;
    private volatile boolean reportPending = true;
    private android.content.pm.PackageInfo hostInfo;
    private String paymentEpoch;
    private final com.nice.mm.core.feature.DpiProcessConfiguration dpiConfiguration =
            new com.nice.mm.core.feature.DpiProcessConfiguration();
    private final String reportSession = java.util.UUID.randomUUID().toString();
    private final long reportStartedAt = System.currentTimeMillis();
    private final long reportStartedElapsed = android.os.SystemClock.elapsedRealtimeNanos();
    private final HostEntryProbe probe;
    private long reportSequence;
    private java.util.Map<String, String> reportedStates = java.util.Map.of();
    private String reportedHealth = "";
    private String reportedSettingsEntry = "";
    private final ContentObserver observer = new ContentObserver(null) {
        @Override public void onChange(boolean selfChange) { requestRefresh(); }
    };

    public HostRuntime(Application context, XposedInterface api) {
        this.context = java.util.Objects.requireNonNull(context);
        this.api = api;
        probe = new HostEntryProbe(reportStartedElapsed, BuildConfig.NICE_ENTRY_DIAGNOSTICS ? this::logDiagnostic : null);
        control = new ControlScheduler(8, this::cleanup,
                error -> reportError("control.operation", error));
        // Services + recovery + settings owner/directory/pinned picker + four entry hooks.
        resources = new ResourceScope(9, error -> reportError("entry.cleanup", error));
        services = new RuntimeServices(api, error -> enqueueError("shared.callback", error));
        services.setRecovery(this::requestRefresh);
        resources.own(services);
        features = FeatureRegistry.withFeatureErrors(ConfigStore.SCHEMA, services, "com.tencent.mm",
                (feature, error) -> enqueueError("feature.lifecycle." + feature, error));
        features.setAuthorization(this::licenseActive);
    }
    /** Runtime-owned recovery survives a failed feature generation and has no idle wakeups. */
    private void installRecoverySignals() throws Exception {
        recoverySignals = resources.acquire(() -> com.nice.mm.runtime.platform.HostRecoverySignals.open(
                context, () -> !closed.get() && (configurationUnavailable || expiry.expired() || features.needsRecovery()
                        || settingsEntryPending() || reportPending),
                () -> !closed.get() && (awaitingInitialConfiguration || features.waitingForHost()
                        || settingsEntryPending()),
                this::requestRefresh, this::requestHostCheck));
    }
    private void requestHostCheck() {
        if (closed.get() || !hostCheckPending.compareAndSet(false, true)) return;
        try {
            // Ordinary slot plus an atomic coalescer leaves both existing keyed slots intact.
            control.submit(null, () -> {
                hostCheckPending.set(false);
                if (closed.get()) return;
                if (!services.hostCurrent(probe.identity)) {
                    retireSettingsEntry("resume");
                    refresh();
                } else if (!expiry.rearmAfterResume()) refresh();
            });
        } catch (RejectedExecutionException rejected) {
            hostCheckPending.set(false);
            if (!closed.get()) close();
        }
    }
    private void retireSettingsEntry(String site) {
        if (!settingsEntryRetired) probe.once(Event.RETIRED, "host_current=false site=" + site);
        settingsEntryRetired = true;
        try {
            if (settingsEntry != null) settingsEntry.close(); // Disable transports before unhooking.
        } finally {
            if (settingsResources != null) settingsResources.close();
            releaseSettingsScopeLease();
        }
    }
    public void start() {
        if (closed.get() || !started.compareAndSet(false, true)) return;
        // NiceEntry calls start immediately after Application.attach(). Register the
        // lifecycle source before dispatching bootstrap work so the first resumed
        // Activity cannot be missed while the control worker initializes config.
        try { installRecoverySignals(); }
        catch (Exception failure) {
            probe.failure(Event.SIGNALS_FAILED, failure);
            reportError("runtime.start", failure); close(); return;
        }
        try { control.submit(null, () -> {
            if (closed.get()) return;
            try {
                probe.once(Event.START, "process=main");
                android.content.pm.PackageInfo info = context.getPackageManager().getPackageInfo("com.tencent.mm", 0);
                hostInfo = info;
                services.initializeHost(context, probe.identity);
                version = services.hostVersion();
                RuntimeFeatures.register(features, context);
                // Prepare and install the native root before any optional config URI grant.
                installSettingsEntry();
                // Business hooks must not wait for the optional settings proxy (especially
                // after an APK update). A cold provider can become visible after first resume.
                awaitingInitialConfiguration = true;
                connectConfiguration();
            } catch (Exception failure) {
                probe.failure(Event.START_FAILED, failure);
                reportError("runtime.start", failure); close();
            }
        }); } catch (RejectedExecutionException ignored) { close(); }
    }
    private void connectConfiguration() { connectConfiguration(null); }
    private void connectConfiguration(android.os.ResultReceiver completion) {
        if (closed.get()) { sendCompletion(completion, 1); return; }
        boolean granted = false;
        try { granted = ConfigConnectionReceiver.hasReadGrant(context); }
        catch (RuntimeException unavailable) {
            probe.failure(Event.GRANT_CHECK_FAILED, unavailable);
            reportError("config.grant_check", unavailable);
        }
        if (!granted) {
            deactivateBusinessRuntime();
            configurationUnavailable = true;
        }
        if (granted) {
            probe.once(Event.GRANT_PRESENT, "read=true");
            // An unavailable snapshot with an existing grant is a read failure, not a reason
            // to send another broadcast and read the provider twice on each retry.
            boolean connected = refresh();
            installSettingsEntry();
            sendCompletion(completion, connected && !configurationUnavailable ? 0 : 1);
            return;
        }
        recoverySignals.dependenciesChanged();
        if (!grantInFlight.compareAndSet(false, true)) {
            queuePendingGrantCompletion(completion);
            return;
        }
        probe.once(Event.GRANT_REQUEST, "read=requested");
        ConfigConnectionReceiver.requestReadGrant(context, result -> {
            try { control.submit(null, () -> {
                grantInFlight.set(false);
                if (closed.get()) {
                    sendCompletion(completion, 1);
                    sendCompletion(takePendingGrantCompletion(), 1);
                    return;
                }
                probe.once(result == 0 ? Event.GRANT_OK : Event.GRANT_FAILED, "source=callback");
                boolean connected = !configurationUnavailable;
                if (result == 0 && configurationUnavailable) connected = refresh();
                else if (result != 0 && configurationUnavailable) reportError("config.grant", new IllegalStateException());
                installSettingsEntry();
                int connectionResult = connected && !configurationUnavailable ? 0 : 1;
                android.os.ResultReceiver waiting = takePendingGrantCompletion();
                sendCompletion(completion, connectionResult);
                if (waiting != completion) sendCompletion(waiting, connectionResult);
            }); } catch (RejectedExecutionException ignored) {
                grantInFlight.set(false);
                sendCompletion(completion, 1);
                sendCompletion(takePendingGrantCompletion(), 1);
            }
        });
    }
    private void queuePendingGrantCompletion(android.os.ResultReceiver completion) {
        if (completion == null) return;
        boolean reject;
        synchronized (grantCompletionLock) {
            reject = closed.get() || pendingGrantCompletion != null;
            if (!reject) pendingGrantCompletion = completion;
        }
        if (reject) sendCompletion(completion, 1);
    }
    private android.os.ResultReceiver takePendingGrantCompletion() {
        synchronized (grantCompletionLock) {
            android.os.ResultReceiver completion = pendingGrantCompletion;
            pendingGrantCompletion = null;
            return completion;
        }
    }
    private static void sendCompletion(android.os.ResultReceiver completion, int result) {
        if (completion == null) return;
        try { completion.send(result, null); }
        catch (RuntimeException ignored) { /* A dead Nice Activity must not break host recovery. */ }
    }
    private void prepareSettingsEntry() {
        if (closed.get() || settingsEntryRetired || settingsEntry != null && settingsEntry.isNativeReady()) return;
        var environment = services.hostEnvironment();
        if (!environment.supports(com.nice.mm.core.host.HostCapability.SETTINGS_ENTRY)) return;
        if (settingsResources != null) {
            // Keep a usable bridge and its successfully rolled-back scope for a native retry.
            if (settingsEntry != null && settingsEntry.isBridgeReady() && settingsEntry.canRetryNativeInstall()) return;
            settingsResources.close();
            if (settingsResources.size() != 0) return; // Failed child cleanup remains charged.
            releaseSettingsScopeLease();
            if (settingsScopeLease != null) return;
            settingsEntry = null;
        }
        ResourceScope entryScope = new ResourceScope(7, error -> enqueueError("settings.cleanup", error), true);
        try {
            AutoCloseable lease = resources.lease(() -> new com.nice.mm.core.lifecycle.DeferredCleanup() {
                @Override public void close() { entryScope.close(); }
                @Override public boolean cleanupComplete() { return entryScope.isClosed() && entryScope.size() == 0; }
            });
            settingsResources = entryScope;
            settingsScopeLease = lease;
            settingsEntry = SettingsEntry.prepare(context, context.getClassLoader(), environment, entryScope,
                    error -> enqueueError("settings.entry", error), this::connectFromSettings);
        } catch (Exception | LinkageError failure) {
            settingsResources = entryScope;
            entryScope.close();
            if (entryScope.size() == 0) releaseSettingsScopeLease();
            probe.failure(Event.PREPARE_FAILED, failure);
            reportError("settings.entry.prepare", failure);
        }
    }
    private void releaseSettingsScopeLease() {
        AutoCloseable lease = settingsScopeLease;
        if (lease == null || settingsResources == null || settingsResources.size() != 0) return;
        try { lease.close(); }
        catch (Exception | LinkageError failure) { reportError("settings.cleanup", failure); }
        if (lease instanceof com.nice.mm.core.lifecycle.DeferredCleanup deferred && deferred.cleanupComplete()) {
            settingsScopeLease = null;
            settingsResources = null;
        }
    }
    private boolean settingsEntryPending() {
        if (closed.get() || settingsEntryRetired) return false;
        if (!services.hostEnvironment().supports(com.nice.mm.core.host.HostCapability.SETTINGS_ENTRY)) return false;
        return settingsEntry == null || !settingsEntry.isNativeReady();
    }
    private String settingsEntryState() {
        if (closed.get() || settingsEntryRetired) return "retired";
        if (!services.hostEnvironment().supports(com.nice.mm.core.host.HostCapability.SETTINGS_ENTRY)) return "unsupported";
        if (settingsEntry != null && settingsEntry.isNativeReady()) return "ready";
        return settingsEntry == null ? "waiting" : "failed";
    }
    private void installSettingsEntry() {
        if (closed.get() || settingsEntryRetired) return;
        if (!settingsEntryPending()) {
            if (BuildConfig.NICE_ENTRY_DIAGNOSTICS) probe.state(settingsEntryState(), SettingsEntry.isReady(), null);
            return;
        }
        if (!services.hostCurrent(probe.identity)) { retireSettingsEntry("install"); return; }
        probe.once(Event.FIRST_CURRENT, "site=install");
        try {
            prepareSettingsEntry();
            if (settingsEntry == null || settingsResources == null) return;
            settingsEntry.installNativeItem(api, context.getClassLoader(), settingsResources,
                    error -> enqueueError("settings.entry", error));
            if (settingsEntry.isNativeReady()) publishStatus();
        } catch (Exception | LinkageError failure) {
            probe.failure(Event.INSTALL_FAILED, failure);
            reportError("settings.entry.install", failure);
        } finally {
            if (BuildConfig.NICE_ENTRY_DIAGNOSTICS) probe.state(settingsEntryState(), SettingsEntry.isReady(), null);
            if (recoverySignals != null) recoverySignals.dependenciesChanged();
        }
    }
    private void connectFromSettings(android.os.ResultReceiver reply) {
        if (reply == null) {
            // A committed edit also notifies the config observer. Coalesce the two signals.
            requestRefresh();
            return;
        }
        try {
            control.submit(null, () -> {
                if (closed.get()) { sendCompletion(reply, 1); return; }
                if (configurationUnavailable) connectConfiguration(reply);
                else {
                    boolean connected = refresh();
                    installSettingsEntry();
                    sendCompletion(reply, connected && !configurationUnavailable ? 0 : 1);
                }
            });
        } catch (RejectedExecutionException rejected) { sendCompletion(reply, 1); }
    }
    private void requestRefresh() {
        if (closed.get()) return;
        try {
            control.submit("refresh", () -> {
                if (configurationUnavailable) connectConfiguration();
                else {
                    refresh();
                    installSettingsEntry();
                }
            });
        } catch (RejectedExecutionException rejected) {
            if (!closed.get()) close();
        }
    }
    private boolean refresh() {
        if (closed.get()) return false;
        Event failureStage = Event.OBSERVER_FAILED;
        try {
            long configStart = System.nanoTime();
            if (!observing) {
                context.getContentResolver().registerContentObserver(ConfigStore.URI, false, observer);
                observing = true;
            }
            failureStage = Event.SNAPSHOT_FAILED;
            com.nice.mm.runtime.license.OfflineLicenseClient.Status license =
                    com.nice.mm.runtime.license.OfflineLicenseClient.read(context);
            if (!license.authorized()) {
                deactivateBusinessRuntime();
                // The authority answered. Keep the settings entry and observer without retrying a denial.
                configurationUnavailable = false;
                awaitingInitialConfiguration = false;
                return true;
            }
            if (expiry.expired()) deactivateBusinessRuntime();
            expiry.arm(license.deadlineElapsedMillis());
            if (!licenseActive()) return expireBusinessRuntime();
            Bundle reply = context.getContentResolver().call(ConfigStore.URI, "snapshot", null, null);
            if (reply == null || !reply.getBoolean("ok")) throw new IllegalStateException("Configuration unavailable");
            byte[] bytes = reply.getByteArray("config");
            if (bytes == null) throw new IllegalStateException("Configuration absent");
            probe.once(Event.SNAPSHOT_OK, "config=present");
            failureStage = Event.DECODE_FAILED;
            boolean groupLeaveCleanupPending = reply.getBoolean("groupLeaveCleanupPending", false);
            if (closed.get()) return false;
            if (!licenseActive()) return expireBusinessRuntime();
            var configuration = new java.util.TreeMap<String, Object>(ConfigStore.SCHEMA.knownValues(ConfigCodec.decode(ConfigStore.SCHEMA, bytes, true)));
            // Bind callbacks to this exact snapshot; never fetch a fresh epoch inside a late callback.
            var inviteEpoch = com.nice.mm.core.feature.GroupLeaveMonitorSettings.COUNT_EPOCH;
            String nextInviteEpoch = reply.getString("groupLeaveEpoch", inviteEpoch.defaultValue());
            if (!inviteEpoch.accepts(nextInviteEpoch)) throw new IllegalStateException("Invalid invitation epoch");
            configuration.put(inviteEpoch.id(), nextInviteEpoch);
            configMillis = elapsedMillis(configStart);
            failureStage = Event.APPLY_FAILED;
            long featureStart = System.nanoTime();
            String nextPaymentEpoch = reply.getString("paymentEpoch", "");
            if (paymentEpoch != null && !paymentEpoch.equals(nextPaymentEpoch))
                features.invalidate(com.nice.mm.core.feature.AutoRedPacketSettings.ID);
            com.nice.mm.runtime.host.conversationanalysis.ConversationAnalysisRuntimeConfig.configure(reply.getBundle("conversationAnalysis"));
            if (!services.hostCurrent(probe.identity)) retireSettingsEntry("refresh"); // Permanently invalidate this runtime's profile.
            var environment = services.hostEnvironment();
            boolean monetSupported = environment.supports(com.nice.mm.core.host.HostCapability.MONET_COLORS);
            try {
                if (monetSupported)
                    com.nice.mm.runtime.host.monet.MonetUiTheme.configure(context, configuration);
                else com.nice.mm.runtime.host.monet.MonetUiTheme.clear();
            } catch (RuntimeException failure) {
                com.nice.mm.runtime.host.monet.MonetUiTheme.clear();
                reportError("monet.ui", failure);
            }
            if (closed.get()) { com.nice.mm.runtime.host.monet.MonetUiTheme.clear(); return false; }
            if (!licenseActive()) return expireBusinessRuntime();
            dpiConfiguration.latch(configuration);
            features.apply(configuration, environment);
            if (!licenseActive()) return expireBusinessRuntime();
            com.nice.mm.runtime.host.voice.VoicePanelRuntime.configure(configuration);
            com.nice.mm.runtime.host.menugrid.MessageMenuGridRuntime.configure(configuration);
            com.nice.mm.runtime.host.entryvisibility.EntryVisibilityRuntime.configure(configuration);
            if (monetSupported)
                com.nice.mm.runtime.host.monet.MonetServices.configurePalette(context, configuration);
            com.nice.mm.runtime.host.homebar.HomeBarOwner.configure(configuration);
            com.nice.mm.runtime.host.chattime.ChatTimeStyleRuntime.configure(configuration);
            com.nice.mm.runtime.host.chattoolbar.ChatToolbarRuntime.configure(configuration);
            com.nice.mm.runtime.host.inputhint.InputHintRuntime.configure(configuration);
            com.nice.mm.runtime.host.membertitle.MemberTitleServices.configure(configuration);
            com.nice.mm.runtime.host.groupbar.GroupBarServices.configure(configuration);
            com.nice.mm.runtime.host.home.HomeServices.configure(configuration);
            com.nice.mm.runtime.host.sidepanel.PanelServices.configure(configuration);
            com.nice.mm.runtime.host.immersive.ImmersiveServices.configure(configuration);
            com.nice.mm.runtime.plugin.HostPluginRuntime.configure(configuration);
            if (!licenseActive()) return expireBusinessRuntime();
            paymentEpoch = nextPaymentEpoch;
            if (!awaitingInitialConfiguration && configurationUnavailable)
                probe.once(Event.CONFIG_RECOVERED, "apply=restored");
            configurationUnavailable = false;
            probe.once(Event.CONFIG_READY, "apply=complete");
            if (awaitingInitialConfiguration) {
                awaitingInitialConfiguration = false;
                // A newly WAITING feature gets its own existing dependency window, even if
                // loading the first configuration used the last configuration retry.
                recoverySignals.resetRetryWindow();
            }
            featureMillis = elapsedMillis(featureStart);
            if (groupLeaveCleanupPending)
                reportError("group_leave_monitor.cleanup", new java.io.IOException("Invitation count cleanup pending"));
            if (!closed.get()) publishStatus();
            return !configurationUnavailable;
        } catch (Exception failure) {
            probe.failure(failureStage, failure);
            configurationUnavailable = true;
            // Configuration or license IPC failure is fail-closed; a later resume can retry.
            deactivateBusinessRuntime();
            reportError("config.connect", failure);
            return false;
        } finally {
            if (recoverySignals != null) recoverySignals.dependenciesChanged();
        }
    }
    private boolean expireBusinessRuntime() {
        configurationUnavailable = true;
        deactivateBusinessRuntime();
        return false;
    }
    private void deactivateBusinessRuntime() {
        expiry.clear();
        features.close();
        com.nice.mm.runtime.host.monet.MonetUiTheme.clear();
        try { com.nice.mm.runtime.host.conversationanalysis.ConversationAnalysisRuntimeConfig.configure(null); }
        catch (Throwable ignored) { }
        var defaults = ConfigStore.SCHEMA.defaults();
        try { com.nice.mm.runtime.host.voice.VoicePanelRuntime.configure(defaults); } catch (Throwable ignored) { }
        try { com.nice.mm.runtime.host.menugrid.MessageMenuGridRuntime.configure(defaults); } catch (Throwable ignored) { }
        try { com.nice.mm.runtime.host.entryvisibility.EntryVisibilityRuntime.configure(defaults); } catch (Throwable ignored) { }
        try { com.nice.mm.runtime.host.homebar.HomeBarOwner.configure(defaults); } catch (Throwable ignored) { }
        try { com.nice.mm.runtime.host.chattime.ChatTimeStyleRuntime.configure(defaults); } catch (Throwable ignored) { }
        try { com.nice.mm.runtime.host.chattoolbar.ChatToolbarRuntime.configure(defaults); } catch (Throwable ignored) { }
        try { com.nice.mm.runtime.host.inputhint.InputHintRuntime.configure(defaults); } catch (Throwable ignored) { }
        try { com.nice.mm.runtime.host.membertitle.MemberTitleServices.configure(defaults); } catch (Throwable ignored) { }
        try { com.nice.mm.runtime.host.groupbar.GroupBarServices.configure(defaults); } catch (Throwable ignored) { }
        try { com.nice.mm.runtime.host.home.HomeServices.configure(defaults); } catch (Throwable ignored) { }
        try { com.nice.mm.runtime.host.sidepanel.PanelServices.configure(defaults); } catch (Throwable ignored) { }
        try { com.nice.mm.runtime.host.immersive.ImmersiveServices.configure(defaults); } catch (Throwable ignored) { }
        try { com.nice.mm.runtime.plugin.HostPluginRuntime.configure(defaults); } catch (Throwable ignored) { }
    }
    private boolean licenseActive() { return !closed.get() && expiry.active(); }
    private static long elapsedMillis(long start) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
    }
    private String currentHealth(java.util.Map<String, String> states) {
        if (closed.get() || configurationUnavailable) return "加载或功能异常";
        if (states.containsValue("FAILED")) return "部分功能异常";
        if (states.containsValue("UNSUPPORTED")) return "部分功能未适配";
        if (states.containsValue("PARTIAL")) return "部分功能可用";
        return states.containsValue("WAITING") ? "等待微信初始化" : "已加载";
    }
    /** State is current registry/config health. Error history cannot overwrite a recovered generation. */
    private void publishStatus() {
        if (closed.get()) return;
        var states = new java.util.TreeMap<String, String>();
        var statuses = features.featureStatuses();
        statuses.forEach((id, featureStatus) -> states.put(id, featureStatus.runtimeState()));
        String health = currentHealth(states);
        String entry = settingsEntryState();
        if (BuildConfig.NICE_ENTRY_DIAGNOSTICS)
            probe.state(entry, SettingsEntry.isReady(), configurationUnavailable ? null
                    : statuses.get(com.nice.mm.core.feature.QuickSettingsSettings.ID));
        boolean initialLoad = !loadedReported && !configurationUnavailable;
        if (!initialLoad && !reportPending && health.equals(reportedHealth) && states.equals(reportedStates)
                && entry.equals(reportedSettingsEntry)) return;
        try {
            Bundle status = initialLoad && hostInfo != null ? loadStatus(hostInfo) : new Bundle();
            status.putString("event", initialLoad ? "loaded" : "state");
            putHealth(status, states, health);
            status.putString("settingsEntry", entry);
            if (send(status)) {
                loadedReported |= initialLoad;
                reportedStates = states;
                reportedHealth = health;
                reportedSettingsEntry = entry;
                reportPending = false;
            }
        } catch (RuntimeException failure) {
            // Optional diagnostic metadata must never disable functioning business installations.
            reportPending = true;
            logDiagnostic("Module status metadata unavailable: " + failure.getClass().getSimpleName());
        }
    }
    private void putHealth(Bundle status, java.util.Map<String, String> states, String health) {
        status.putString("state", health);
        for (var entry : states.entrySet()) status.putString("feature." + entry.getKey(), entry.getValue());
    }
    private Bundle loadStatus(android.content.pm.PackageInfo info) {
        Bundle status = new Bundle(); status.putString("event", "loaded");
        status.putString("startupMillis", Long.toString(elapsedMillis(startupNanos)));
        status.putString("configMillis", Long.toString(configMillis));
        status.putString("featureMillis", Long.toString(featureMillis));
        status.putString("framework", api.getFrameworkName());
        status.putString("frameworkVersion", api.getFrameworkVersion());
        status.putString("frameworkCode", Long.toString(api.getFrameworkVersionCode()));
        status.putString("api", Integer.toString(api.getApiVersion()));
        status.putString("properties", Long.toString(api.getFrameworkProperties()));
        status.putString("hostName", context.getApplicationInfo().loadLabel(context.getPackageManager()).toString());
        status.putString("hostPackage", context.getPackageName());
        status.putString("hostVersion", info.versionName);
        status.putString("hostCode", Long.toString(version));
        status.putString("process", "com.tencent.mm");
        status.putString("uid", Integer.toString(context.getApplicationInfo().uid));
        status.putString("minSdk", Integer.toString(context.getApplicationInfo().minSdkVersion));
        status.putString("targetSdk", Integer.toString(context.getApplicationInfo().targetSdkVersion));
        status.putString("source", context.getApplicationInfo().sourceDir);
        status.putString("abi", android.os.Process.is64Bit() ? "64 bit" : "32 bit");
        status.putString("android", Build.VERSION.RELEASE);
        status.putString("sdk", Integer.toString(Build.VERSION.SDK_INT));
        return status;
    }
    private void enqueueError(String stage, Throwable failure) {
        if (closed.get() || !errorBudget.acquire(System.nanoTime())) return;
        try { control.submit("diagnostic", () -> reportErrorAccepted(stage, failure)); }
        catch (RejectedExecutionException ignored) { /* Bounded diagnostics never block a host callback. */ }
    }
    private void reportError(String stage, Throwable failure) {
        if (closed.get()) return;
        if (errorBudget.acquire(System.nanoTime())) reportErrorAccepted(stage, failure);
        else publishStatus(); // Limit historical errors, never hide a change in actual health.
    }
    private void reportErrorAccepted(String stage, Throwable failure) {
        if (closed.get()) return; // A queued diagnostic may reach the worker after close().
        // Messages can contain host content. Emit only reason classes and module code locations.
        StringBuilder reason = new StringBuilder(stage).append(": ").append(failure.getClass().getSimpleName());
        Throwable cause = failure.getCause();
        if (cause != null) reason.append(" <- ").append(cause.getClass().getSimpleName());
        for (StackTraceElement frame : failure.getStackTrace()) {
            if (frame.getClassName().startsWith("com.nice.mm.")) {
                reason.append(" @ ").append(frame.getClassName()).append('.').append(frame.getMethodName())
                    .append(':').append(frame.getLineNumber()); break;
            }
        }
        Bundle status;
        try { status = !loadedReported && hostInfo != null ? loadStatus(hostInfo) : new Bundle(); }
        catch (RuntimeException ignored) { status = new Bundle(); }
        status.putString("event", "error"); status.putString("reason", reason.toString());
        var states = new java.util.TreeMap<String, String>();
        features.featureStatuses().forEach((id, featureStatus) -> states.put(id, featureStatus.runtimeState()));
        String health = currentHealth(states);
        putHealth(status, states, health);
        status.putString("settingsEntry", settingsEntryState());
        if (send(status)) {
            reportedStates = states;
            reportedHealth = health;
            reportedSettingsEntry = settingsEntryState();
            if (loadedReported) reportPending = false;
        }
    }
    private boolean send(Bundle status) {
        if (closed.get()) return false;
        status.putString("session", reportSession);
        status.putLong("startedAt", reportStartedAt);
        status.putLong("startedElapsed", reportStartedElapsed);
        status.putLong("sequence", ++reportSequence);
        try {
            Bundle reply = context.getContentResolver().call(ConfigStore.URI, "report", null, status);
            if (reply == null || !reply.getBoolean("ok"))
                throw new IllegalStateException("Status report rejected");
            probe.reportAccepted();
            return true;
        }
        catch (RuntimeException unavailable) {
            probe.failure(Event.REPORT_FAILED, unavailable);
            reportPending = true; logDiagnostic("Module status reporting unavailable: "
                    + status.getString("event") + " / " + status.getString("reason", "")
                    + " / " + unavailable.getClass().getSimpleName()); return false; }
    }
    private void logDiagnostic(String summary) {
        try { api.log(android.util.Log.ERROR, "Nice", summary); }
        catch (RuntimeException | LinkageError ignored) { /* Fallback reporting cannot break business refresh. */ }
    }
    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        sendCompletion(takePendingGrantCompletion(), 1);
        expiry.close();
        com.nice.mm.runtime.host.monet.MonetUiTheme.clear();
        control.close();
    }
    private void cleanup() {
        if (!cleanupClaimed.compareAndSet(false, true)) return;
        deactivateBusinessRuntime();
        try {
            if (observing) {
                observing = false;
                try { context.getContentResolver().unregisterContentObserver(observer); }
                catch (RuntimeException ignored) { /* Do not perform Binder or disk diagnostics during cleanup. */ }
            }
        } finally {
            try { features.close(); }
            finally { resources.close(); }
        }
    }
}
