package com.nice.mm.runtime.platform;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import java.lang.ref.WeakReference;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Runtime-owned lifecycle recovery with one bounded retry window at a time; no retained Activity. */
public final class HostRecoverySignals implements Application.ActivityLifecycleCallbacks, AutoCloseable {
    private static WeakReference<HostRecoverySignals> runtimeOwner = new WeakReference<>(null);
    private static WeakReference<HostRecoverySignals> resumedOwner = new WeakReference<>(null);
    private static WeakReference<Activity> resumedActivity = new WeakReference<>(null);
    /** Replay only the latest live runtime's weak resume identity to late-installed UI owners. */
    public static synchronized Activity resumedActivity() {
        HostRecoverySignals owner = resumedOwner.get();
        return owner == null || owner.closed ? null : resumedActivity.get();
    }
    /** Capture runtime identity before the first resume without retaining its resources. */
    public static synchronized WeakReference<HostRecoverySignals> uiCleanupToken() {
        return new WeakReference<>(runtimeOwner.get());
    }
    /** One completed UI generation asks its own coalesced control worker to retry. */
    public static void uiCleanupCompleted(WeakReference<HostRecoverySignals> token) {
        HostRecoverySignals owner = token.get();
        synchronized (HostRecoverySignals.class) {
            if (owner == null || owner.closed || runtimeOwner.get() != owner) return;
        }
        // Do not gate on needed: the main cleanup can finish before apply publishes FAILED.
        // The callback only enqueues the existing refresh; shutdown rechecks its own closed flag.
        try { owner.refresh.run(); }
        catch (RuntimeException ignored) { /* A rejected signal must not undo completed UI cleanup. */ }
    }
    private void rememberResumed(Activity activity) {
        synchronized (HostRecoverySignals.class) {
            if (closed) return;
            resumedOwner = new WeakReference<>(this);
            resumedActivity = new WeakReference<>(activity);
        }
    }
    private void forgetResumed(Activity activity, boolean all) {
        synchronized (HostRecoverySignals.class) {
            if (resumedOwner.get() != this || !all && resumedActivity.get() != activity) return;
            if (all) resumedOwner.clear();
            resumedActivity.clear();
        }
    }
    private final Application application;
    private final BooleanSupplier needed;
    private final Runnable refresh;
    private final Runnable resumed;
    private final BooleanSupplier waiting;
    private final android.os.Handler handler;
    private static final long[] RETRY_DELAYS = {250, 500, 1000, 2000, 4000};
    private final Object retryLock = new Object();
    private int retryCount;
    private Runnable pendingRetry;
    private volatile boolean closed;
    private HostRecoverySignals(Application application, BooleanSupplier needed,
                                BooleanSupplier waiting, Runnable refresh, Runnable resumed) {
        this.application = Objects.requireNonNull(application);
        this.needed = Objects.requireNonNull(needed);
        this.waiting = waiting;
        this.refresh = Objects.requireNonNull(refresh);
        this.resumed = Objects.requireNonNull(resumed);
        handler = waiting == null ? null : new android.os.Handler(android.os.Looper.getMainLooper());
    }
    public static HostRecoverySignals open(Application application, BooleanSupplier needed, Runnable refresh) {
        return open(application, needed, null, refresh);
    }
    public static HostRecoverySignals open(Application application, BooleanSupplier needed,
                                           BooleanSupplier waiting, Runnable refresh) {
        return open(application, needed, waiting, refresh, () -> { });
    }
    /** Resume identity checks enqueue work even when the runtime is otherwise healthy. */
    public static HostRecoverySignals open(Application application, BooleanSupplier needed,
                                           BooleanSupplier waiting, Runnable refresh, Runnable resumed) {
        HostRecoverySignals signals = new HostRecoverySignals(application, needed, waiting, refresh, resumed);
        try { application.registerActivityLifecycleCallbacks(signals); }
        catch (RuntimeException | Error failure) {
            signals.closed = true;
            try { application.unregisterActivityLifecycleCallbacks(signals); }
            catch (RuntimeException | Error ignored) { }
            throw failure;
        }
        synchronized (HostRecoverySignals.class) { runtimeOwner = new WeakReference<>(signals); }
        return signals;
    }
    /** Control worker calls after applying the latest config; zero callbacks when not waiting. */
    public void dependenciesChanged() {
        if (handler == null) return;
        synchronized (retryLock) {
            if (closed || !waiting.getAsBoolean()) {
                clearRetryWindow();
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
    /** Control worker ends an exhausted configuration window before starting a dependency window. */
    public void resetRetryWindow() {
        synchronized (retryLock) { clearRetryWindow(); }
    }
    private void clearRetryWindow() {
        if (pendingRetry != null) handler.removeCallbacks(pendingRetry);
        pendingRetry = null;
        retryCount = 0;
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
        rememberResumed(activity);
        if (waiting != null && waiting.getAsBoolean()) {
            synchronized (retryLock) {
                if (pendingRetry == null && retryCount >= RETRY_DELAYS.length) retryCount = 0;
            }
        }
        if (needed.getAsBoolean()) refresh.run();
        else resumed.run();
        dependenciesChanged();
    }
    @Override public void close() {
        closed = true;
        synchronized (HostRecoverySignals.class) {
            if (runtimeOwner.get() == this) runtimeOwner.clear();
        }
        forgetResumed(null, true);
        resetRetryWindow();
        // Repeat unregister if the platform previously failed; retain runtime ownership on failure.
        application.unregisterActivityLifecycleCallbacks(this);
    }
    @Override public void onActivityCreated(Activity activity, Bundle state) { }
    @Override public void onActivityStarted(Activity activity) { }
    @Override public void onActivityPaused(Activity activity) { forgetResumed(activity, false); }
    @Override public void onActivityStopped(Activity activity) { forgetResumed(activity, false); }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
    @Override public void onActivityDestroyed(Activity activity) { forgetResumed(activity, false); }
}
