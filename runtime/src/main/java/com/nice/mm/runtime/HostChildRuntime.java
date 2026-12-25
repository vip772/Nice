package com.nice.mm.runtime;

import android.app.Application;
import android.os.Bundle;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.DpiProcessConfiguration;
import com.nice.mm.core.feature.DpiSettings;
import com.nice.mm.core.feature.DisableHotUpdateSettings;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.lifecycle.ControlScheduler;
import com.nice.mm.core.lifecycle.ErrorBudget;
import com.nice.mm.core.lifecycle.ResourceScope;
import com.nice.mm.runtime.config.ConfigConnectionReceiver;
import com.nice.mm.runtime.config.ConfigStore;
import com.nice.mm.runtime.license.OfflineLicenseExpiry;
import com.nice.mm.runtime.features.dpi.DpiFeature;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import io.github.libxposed.api.XposedInterface;
import java.util.TreeMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Minimal private-process controller: only applicable DPI and hot-update definitions.
 * One coalesced control lane (2 ordinary/2 keyed slots, idle timeout 15 s); no main UI/status.
 * Disabled startup exits. Live or unlicensed children share one configuration/license observer;
 * enabling in a previously exited child requires the full restart stated on the settings page.
 */
final class HostChildRuntime implements AutoCloseable {
    private final Application application;
    private final XposedInterface api;
    private final ControlScheduler control;
    private final FeatureRegistry features;
    private final RuntimeServices services;
    private final boolean supportsDpi;
    private AutoCloseable observerLease;
    private HostRecoverySignals recoverySignals;
    private final android.database.ContentObserver observer = new android.database.ContentObserver(null) {
        @Override public void onChange(boolean selfChange) { request(); }
    };
    private final ResourceScope resources;
    private final DpiProcessConfiguration configuration = new DpiProcessConfiguration();
    private final AtomicBoolean closed = new AtomicBoolean(), started = new AtomicBoolean(), connecting = new AtomicBoolean();
    private final ErrorBudget errors = new ErrorBudget(TimeUnit.SECONDS.toNanos(5));
    private volatile boolean unavailable = true, retryConfiguration, logging;
    private final OfflineLicenseExpiry expiry = new OfflineLicenseExpiry(this::request);

    HostChildRuntime(Application application, XposedInterface api, String process) {
        if (!DisableHotUpdateSettings.childProcess(process)) throw new IllegalArgumentException("Unsupported host child process");
        supportsDpi = DpiSettings.childProcess(process);
        this.application = application;
        this.api = api;
        control = new ControlScheduler(2, this::cleanup, this::error);
        resources = new ResourceScope(3, this::error); // Service domain, lifecycle recovery and optional config observer.
        var definitions = FeatureDefinitions.all().stream().filter(d ->
                d.id().equals(DisableHotUpdateSettings.ID) || supportsDpi && d.id().equals(DpiSettings.ID)).toList();
        services = new RuntimeServices(api, this::error, definitions);
        services.setRecovery(this::request);
        resources.own(services);
        features = new FeatureRegistry(ConfigStore.SCHEMA, services, process, this::error);
        features.setAuthorization(this::licenseActive);
        for (var definition : definitions) {
            if (definition.id().equals(DpiSettings.ID)) features.register(definition, context -> DpiFeature.installChild(context, application));
            else features.register(definition, context ->
                    com.nice.mm.runtime.features.hotupdate.DisableHotUpdateFeature.install(context, application));
        }
    }
    void start() {
        if (!started.compareAndSet(false, true) || closed.get()) return;
        submit(null, () -> {
            try {
                services.initializeHost(application);
                if (!services.hostEnvironment().profile().recognized()) { close(); return; }
                recoverySignals = resources.acquire(() -> HostRecoverySignals.open(application,
                        () -> !closed.get() && (unavailable || expiry.expired() || features.needsRecovery()),
                        () -> !closed.get() && retryConfiguration, this::request, this::checkHost));
                connect();
            } catch (Exception failure) { error(failure); close(); }
        });
    }
    private void request() { submit("refresh", this::connect); }
    private final AtomicBoolean hostCheckPending = new AtomicBoolean();
    private void checkHost() {
        if (closed.get() || !hostCheckPending.compareAndSet(false, true)) return;
        try {
            control.submit(null, () -> {
                hostCheckPending.set(false);
                if (closed.get()) return;
                if (!services.hostCurrent()) { features.close(); close(); }
                else if (!expiry.rearmAfterResume()) connect();
            });
        } catch (RejectedExecutionException rejected) {
            hostCheckPending.set(false);
            if (!closed.get()) error(rejected);
        }
    }
    private void submit(String key, Runnable work) {
        if (closed.get()) return;
        try { control.submit(key, () -> { if (!closed.get()) work.run(); }); }
        catch (RejectedExecutionException rejected) { if (!closed.get()) error(rejected); }
    }
    private void connect() {
        boolean granted = false;
        try { granted = ConfigConnectionReceiver.hasReadGrant(application); }
        catch (RuntimeException failure) { error(failure); }
        if (granted) { refresh(); return; }
        unavailable = true;
        retryConfiguration = true;
        deactivateBusinessRuntime();
        // These processes can be started by services and may never resume an Activity.
        recoverySignals.dependenciesChanged();
        if (!connecting.compareAndSet(false, true)) return;
        // One grant at a time; the child uses only the refresh and grant keys.
        ConfigConnectionReceiver.requestReadGrant(application, code -> submit("grant", () -> {
            connecting.set(false);
            if (!unavailable) return;
            if (code == 0) refresh();
            else error(new IllegalStateException("Child configuration grant unavailable"));
        }));
    }
    private void refresh() {
        if (closed.get()) return;
        boolean reading = true;
        try {
            // Subscribe before reading, so activation between the two calls cannot be lost.
            if (observerLease == null) {
                observerLease = resources.lease(() -> {
                    application.getContentResolver().registerContentObserver(ConfigStore.URI, false, observer);
                    return () -> application.getContentResolver().unregisterContentObserver(observer);
                });
            }
            var license = com.nice.mm.runtime.license.OfflineLicenseClient.read(application);
            if (!license.authorized()) {
                stopUnauthorized();
                return;
            }
            if (expiry.expired()) deactivateBusinessRuntime();
            expiry.arm(license.deadlineElapsedMillis());
            if (!licenseActive()) { stopUnauthorized(); return; }
            Bundle reply = application.getContentResolver().call(ConfigStore.URI, "snapshot", null, null);
            if (reply == null || !reply.getBoolean("ok"))
                throw new IllegalStateException("Child configuration unavailable");
            reading = false; // A malformed payload needs a new configuration, not another IPC attempt.
            byte[] bytes = reply.getByteArray("config");
            if (bytes == null) throw new IllegalStateException("Child configuration absent");
            var values = new TreeMap<String, Object>(ConfigStore.SCHEMA.knownValues(
                    ConfigCodec.decode(ConfigStore.SCHEMA, bytes, true)));
            logging = (Boolean) values.get(ConfigSchema.LOGGING_ENABLED.id());
            services.hostCurrent();
            if (!licenseActive()) { stopUnauthorized(); return; }
            configuration.latch(values);
            boolean hotUpdate = Boolean.TRUE.equals(values.get(DisableHotUpdateSettings.ENABLED.id()));
            features.apply(values, services.hostEnvironment());
            if (!licenseActive()) { stopUnauthorized(); return; }
            unavailable = false;
            retryConfiguration = false;
            if (!hotUpdate && !(supportsDpi && Boolean.TRUE.equals(values.get(DpiSettings.ENABLED.id())))
                    && !features.needsRecovery()) close();
        } catch (Exception failure) {
            unavailable = true;
            retryConfiguration = reading;
            deactivateBusinessRuntime();
            error(failure);
        }
        finally { recoverySignals.dependenciesChanged(); }
    }
    private void stopUnauthorized() {
        unavailable = false;
        retryConfiguration = false;
        deactivateBusinessRuntime();
    }
    private void deactivateBusinessRuntime() {
        expiry.clear();
        features.close();
    }
    private boolean licenseActive() { return !closed.get() && expiry.active(); }
    private void error(Throwable failure) {
        // Never overwrite the main runtime's state/session; no arbitrary exception message/user data.
        if (!logging || !errors.acquire(System.nanoTime())) return;
        try { api.log(android.util.Log.ERROR, "Nice", "host.child: " + failure.getClass().getSimpleName()); }
        catch (RuntimeException | LinkageError ignored) { }
    }
    @Override public void close() {
        if (closed.compareAndSet(false, true)) {
            expiry.close();
            control.close();
        }
    }
    private void cleanup() { try { features.close(); } finally { resources.close(); } }
}
