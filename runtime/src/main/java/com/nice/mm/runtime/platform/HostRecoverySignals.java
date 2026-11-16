package com.nice.mm.runtime.platform;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Runtime-owned lifecycle recovery and one bounded startup wait window; no retained Activity. */
public final class HostRecoverySignals implements Application.ActivityLifecycleCallbacks, AutoCloseable {
    private final Application application;
    private final BooleanSupplier needed;
    private final Runnable refresh;
    private final BooleanSupplier waiting;
    private final android.os.Handler handler;
    private static final long[] RETRY_DELAYS = {250, 500, 1000, 2000, 4000};
    private final Object retryLock = new Object();
    private int retryCount;
    private Runnable pendingRetry;
    private volatile boolean closed;
    private HostRecoverySignals(Application application, BooleanSupplier needed,
                                BooleanSupplier waiting, Runnable refresh) {
        this.application = Objects.requireNonNull(application);
        this.needed = Objects.requireNonNull(needed);
        this.waiting = waiting;
        this.refresh = Objects.requireNonNull(refresh);
        handler = waiting == null ? null : new android.os.Handler(android.os.Looper.getMainLooper());
    }
    public static HostRecoverySignals open(Application application, BooleanSupplier needed, Runnable refresh) {
        return open(application, needed, null, refresh);
    }
    public static HostRecoverySignals open(Application application, BooleanSupplier needed,
                                           BooleanSupplier waiting, Runnable refresh) {
        HostRecoverySignals signals = new HostRecoverySignals(application, needed, waiting, refresh);
        try { application.registerActivityLifecycleCallbacks(signals); }
        catch (RuntimeException | Error failure) {
            signals.closed = true;
            try { application.unregisterActivityLifecycleCallbacks(signals); }
            catch (RuntimeException | Error ignored) { }
            throw failure;
        }
        return signals;
    }
    /** Control worker calls after applying the latest config; zero callbacks when not waiting. */
    public void dependenciesChanged() {
        if (handler == null) return;
        synchronized (retryLock) {
            if (closed || !waiting.getAsBoolean()) {
                if (pendingRetry != null) handler.removeCallbacks(pendingRetry);
                pendingRetry = null;
                retryCount = 0;
                return;
            }
            if (pendingRetry != null || retryCount >= RETRY_DELAYS.length) return;
            long delay = RETRY_DELAYS[retryCount++];
            Runnable next = new Runnable() {
                @Override public void run() { retryDependencies(this); }
            };
            pendingRetry = next;
            if (!handler.postDelayed(next, delay)) pendingRetry = null;
        }
    }
    private void retryDependencies(Runnable callback) {
        synchronized (retryLock) {
            if (pendingRetry != callback) return;
            pendingRetry = null;
            if (closed || !waiting.getAsBoolean()) return;
        }
        // Only enqueue the existing coalesced control operation; no database work on main.
        refresh.run();
        // The control operation calls dependenciesChanged() on completion. A slow install
        // must not consume the remaining retry window before the last attempt has finished.
    }
    @Override public void onActivityResumed(Activity activity) {
        if (closed) return;
        if (waiting != null && waiting.getAsBoolean()) {
            synchronized (retryLock) {
                if (pendingRetry == null && retryCount >= RETRY_DELAYS.length) retryCount = 0;
            }
        }
        if (needed.getAsBoolean()) refresh.run();
        dependenciesChanged();
    }
    @Override public void close() {
        closed = true;
        if (handler != null) synchronized (retryLock) {
            if (pendingRetry != null) handler.removeCallbacks(pendingRetry);
            pendingRetry = null;
        }
        // Repeat unregister if the platform previously failed; retain runtime ownership on failure.
        application.unregisterActivityLifecycleCallbacks(this);
    }
    @Override public void onActivityCreated(Activity activity, Bundle state) { }
    @Override public void onActivityStarted(Activity activity) { }
    @Override public void onActivityPaused(Activity activity) { }
    @Override public void onActivityStopped(Activity activity) { }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
    @Override public void onActivityDestroyed(Activity activity) { }
}
