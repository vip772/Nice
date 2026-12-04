package com.nice.mm.runtime;

import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.ResultReceiver;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.DpiProcessConfiguration;
import com.nice.mm.core.feature.DpiSettings;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.lifecycle.ControlScheduler;
import com.nice.mm.core.lifecycle.ErrorBudget;
import com.nice.mm.core.lifecycle.ResourceScope;
import com.nice.mm.runtime.config.ConfigConnectionReceiver;
import com.nice.mm.runtime.config.ConfigStore;
import com.nice.mm.runtime.config.ReceiverTransport;
import com.nice.mm.runtime.features.dpi.DpiFeature;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import io.github.libxposed.api.XposedInterface;
import java.util.List;
import java.util.TreeMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** DPI only: never starts the main-process feature table, settings entry or status publisher.
 * One coalesced control lane (2 ordinary/2 keyed slots, idle timeout 15 s), no observer/polling.
 * Configuration is authenticated by the existing fixed-package URI grant and provider.
 */
final class DpiChildRuntime implements AutoCloseable {
    private final Application application;
    private final XposedInterface api;
    private final ControlScheduler control;
    private final FeatureRegistry features;
    private final ResourceScope resources;
    private final DpiProcessConfiguration configuration = new DpiProcessConfiguration();
    private final AtomicBoolean closed = new AtomicBoolean(), started = new AtomicBoolean(), connecting = new AtomicBoolean();
    private final ErrorBudget errors = new ErrorBudget(TimeUnit.SECONDS.toNanos(5));
    private volatile boolean unavailable = true, logging;
    private long version;

    DpiChildRuntime(Application application, XposedInterface api, String process) {
        if (!DpiSettings.childProcess(process)) throw new IllegalArgumentException("Unsupported DPI process");
        this.application = application;
        this.api = api;
        control = new ControlScheduler(2, this::cleanup, this::error);
        resources = new ResourceScope(2, this::error); // DPI service domain + lifecycle recovery.
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(DpiSettings.ID)).findFirst().orElseThrow();
        RuntimeServices services = new RuntimeServices(api, this::error, List.of(definition));
        services.setRecovery(this::request);
        resources.own(services);
        features = new FeatureRegistry(ConfigStore.SCHEMA, services, process, this::error);
        features.register(definition, context -> DpiFeature.install(context, application));
    }
    void start() {
        if (!started.compareAndSet(false, true) || closed.get()) return;
        submit(null, () -> {
            try {
                var info = application.getPackageManager().getPackageInfo("com.tencent.mm", 0);
                version = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
                if (version != 3180L) { close(); return; }
                resources.acquire(() -> HostRecoverySignals.open(application,
                        () -> !closed.get() && (unavailable || features.needsRecovery()), this::request));
                connect();
            } catch (Exception failure) { error(failure); close(); }
        });
    }
    private void request() { submit("refresh", this::connect); }
    private void submit(String key, Runnable work) {
        if (closed.get()) return;
        try { control.submit(key, () -> { if (!closed.get()) work.run(); }); }
        catch (RejectedExecutionException rejected) { if (!closed.get()) error(rejected); }
    }
    private void connect() {
        if (ConfigConnectionReceiver.connectIfGranted(application, this::refresh)) return;
        if (!connecting.compareAndSet(false, true)) return;
        AtomicBoolean delivered = new AtomicBoolean();
        java.util.function.IntConsumer complete = code -> {
            if (!delivered.compareAndSet(false, true)) return;
            connecting.set(false);
            submit("refresh", () -> { if (code == 0) refresh(); else error(new IllegalStateException("DPI configuration grant unavailable")); });
        };
        ResultReceiver receiver = new ResultReceiver(null) {
            @Override protected void onReceiveResult(int code, Bundle data) { complete.accept(code); }
        };
        Intent intent = new Intent().setComponent(new ComponentName("com.nice.mm",
                "com.nice.mm.runtime.config.ConfigConnectionReceiver"));
        intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES | Intent.FLAG_RECEIVER_FOREGROUND);
        intent.putExtra(ConfigConnectionReceiver.REPLY, ReceiverTransport.remote(receiver));
        try {
            application.sendOrderedBroadcast(intent, null, new android.content.BroadcastReceiver() {
                @Override public void onReceive(android.content.Context context, Intent request) { complete.accept(getResultCode()); }
            }, null, 1, null, null);
        } catch (RuntimeException failure) { complete.accept(1); }
    }
    private boolean refresh() {
        if (closed.get()) return false;
        try {
            Bundle reply = application.getContentResolver().call(ConfigStore.URI, "snapshot", null, null);
            if (reply == null || !reply.getBoolean("ok") || reply.getByteArray("config") == null)
                throw new IllegalStateException("DPI configuration unavailable");
            var values = new TreeMap<String, Object>(ConfigCodec.decode(ConfigStore.SCHEMA, reply.getByteArray("config"), true));
            logging = (Boolean) values.get(ConfigSchema.LOGGING_ENABLED.id());
            configuration.latch(values);
            if (closed.get()) return false;
            features.apply(values, version);
            unavailable = false;
            if (!DpiSettings.ENABLED.type().cast(values.get(DpiSettings.ENABLED.id()))) close();
            return true;
        } catch (Exception failure) { unavailable = true; error(failure); return false; }
    }
    private void error(Throwable failure) {
        // Never overwrite the main runtime's state/session; no arbitrary exception message/user data.
        if (!logging || !errors.acquire(System.nanoTime())) return;
        try { api.log(android.util.Log.ERROR, "Nice", "dpi.child: " + failure.getClass().getSimpleName()); }
        catch (RuntimeException | LinkageError ignored) { }
    }
    @Override public void close() { if (closed.compareAndSet(false, true)) control.close(); }
    private void cleanup() { try { features.close(); } finally { resources.close(); } }
}
