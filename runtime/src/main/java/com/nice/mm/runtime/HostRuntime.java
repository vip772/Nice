package com.nice.mm.runtime;

import android.app.Application;
import android.database.ContentObserver;
import android.os.Build;
import android.os.Bundle;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.lifecycle.ResourceScope;
import com.nice.mm.runtime.config.ConfigStore;
import com.nice.mm.runtime.entry.SettingsEntry;
import io.github.libxposed.api.XposedInterface;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** One bounded event-driven control worker. Injection starts runtime without a global toggle. */
public final class HostRuntime implements AutoCloseable {
    private final Application context;
    private final XposedInterface api;
    private final ThreadPoolExecutor control;
    private final ResourceScope resources;
    private final FeatureRegistry features;
    private final AtomicBoolean dirty = new AtomicBoolean();
    private final AtomicBoolean scheduled = new AtomicBoolean();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicBoolean started = new AtomicBoolean();
    private final AtomicBoolean cleanupClaimed = new AtomicBoolean();
    private final AtomicBoolean cleanupScheduled = new AtomicBoolean();
    private final com.nice.mm.core.lifecycle.ErrorBudget errorBudget =
            new com.nice.mm.core.lifecycle.ErrorBudget(TimeUnit.SECONDS.toNanos(5));
    private long version;
    private volatile boolean observing;
    private boolean loadedReported;
    private final ContentObserver observer = new ContentObserver(null) {
        @Override public void onChange(boolean selfChange) { requestRefresh(); }
    };

    public HostRuntime(Application context, XposedInterface api) {
        this.context = java.util.Objects.requireNonNull(context);
        this.api = api;
        control = new ThreadPoolExecutor(1, 1, 15, TimeUnit.SECONDS, new ArrayBlockingQueue<>(4), work -> {
            Thread thread = new Thread(work, "Nice-control"); thread.setDaemon(true); return thread;
        }, new ThreadPoolExecutor.AbortPolicy());
        control.allowCoreThreadTimeOut(true);
        resources = new ResourceScope(8, error -> reportError("entry.cleanup", error));
        features = new FeatureRegistry(ConfigStore.SCHEMA, error -> reportError("feature.lifecycle", error));
    }
    public void start() {
        if (closed.get() || !started.compareAndSet(false, true)) return;
        try { control.execute(() -> {
            if (closed.get()) return;
            try {
                android.content.pm.PackageInfo info = context.getPackageManager().getPackageInfo("com.tencent.mm", 0);
                version = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
                if (version == 3180L) SettingsEntry.install(context, api, context.getClassLoader(), resources,
                        error -> enqueueError("settings.entry", error), this::connectFromSettings);
                else reportError("settings.unsupported_version", new IllegalStateException());
                refresh();
            } catch (Exception failure) { reportError("runtime.start", failure); close(); }
        }); } catch (RejectedExecutionException ignored) { close(); }
    }
    private void requestRefresh() {
        dirty.set(true);
        if (closed.get() || !scheduled.compareAndSet(false, true)) return;
        try {
            control.execute(() -> {
                try {
                    do { dirty.set(false); if (!closed.get()) refresh(); }
                    while (dirty.get() && !closed.get());
                } finally {
                    scheduled.set(false);
                    if (dirty.get() && !closed.get()) requestRefresh();
                }
            });
        } catch (RejectedExecutionException ignored) { scheduled.set(false); }
    }
    private void connectFromSettings(android.os.ResultReceiver reply) {
        if (closed.get()) return;
        try {
            control.execute(() -> {
                if (!closed.get()) refresh();
                if (!closed.get() && reply != null) reply.send(0, null);
            });
        } catch (RejectedExecutionException ignored) { }
    }
    private void refresh() {
        if (closed.get()) return;
        try {
            if (!observing) {
                context.getContentResolver().registerContentObserver(ConfigStore.URI, false, observer);
                observing = true;
            }
            Bundle reply = context.getContentResolver().call(ConfigStore.URI, "snapshot", null, null);
            if (reply == null || !reply.getBoolean("ok")) throw new IllegalStateException("Configuration unavailable");
            byte[] bytes = reply.getByteArray("config");
            if (bytes == null) throw new IllegalStateException("Configuration absent");
            if (closed.get()) return;
            features.apply(ConfigCodec.decode(ConfigStore.SCHEMA, bytes, true), version);
            if (!closed.get() && !loadedReported) {
                android.content.pm.PackageInfo info = context.getPackageManager().getPackageInfo("com.tencent.mm", 0);
                loadedReported = reportLoaded(info);
            }
        } catch (Exception failure) {
            // Configuration failure disables features, but the recovery settings entry remains installed.
            features.close();
            reportError("config.connect", failure);
        }
    }
    private boolean reportLoaded(android.content.pm.PackageInfo info) {
        Bundle status = new Bundle(); status.putString("event", "loaded");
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
        return send(status);
    }
    private void enqueueError(String stage, Throwable failure) {
        if (closed.get() || !errorBudget.acquire(System.nanoTime())) return;
        try { control.execute(() -> reportErrorAccepted(stage, failure)); }
        catch (RejectedExecutionException ignored) { /* Bounded diagnostics never block a host callback. */ }
    }
    private void reportError(String stage, Throwable failure) {
        if (!errorBudget.acquire(System.nanoTime())) return;
        reportErrorAccepted(stage, failure);
    }
    private void reportErrorAccepted(String stage, Throwable failure) {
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
        Bundle status = new Bundle(); status.putString("event", "error"); status.putString("reason", reason.toString());
        send(status);
    }
    private boolean send(Bundle status) {
        try {
            Bundle reply = context.getContentResolver().call(ConfigStore.URI, "report", null, status);
            if (reply == null || !reply.getBoolean("ok"))
                throw new IllegalStateException("Status report rejected");
            return true;
        }
        catch (RuntimeException unavailable) { api.log(android.util.Log.ERROR, "Nice", "Module status reporting unavailable: "
                    + status.getString("event") + " / " + status.getString("reason", "")
                    + " / " + unavailable.getClass().getSimpleName()); return false; }
    }
    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        // Cleanup belongs to the control worker. Never wait for Binder or hooks on the caller.
        try {
            control.execute(this::cleanup);
            cleanupScheduled.set(true);
            control.shutdown();
        } catch (RejectedExecutionException ignored) {
            Thread retry = new Thread(() -> {
                while (!cleanupScheduled.get() && !control.isShutdown()) {
                    try {
                        control.execute(this::cleanup);
                        cleanupScheduled.set(true);
                        control.shutdown();
                    } catch (RejectedExecutionException full) {
                        try { Thread.sleep(10); }
                        catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            return;
                        }
                    }
                }
            }, "Nice-cleanup");
            retry.setDaemon(true);
            retry.start();
        }
    }
    private void cleanup() {
        if (!cleanupClaimed.compareAndSet(false, true)) return;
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
