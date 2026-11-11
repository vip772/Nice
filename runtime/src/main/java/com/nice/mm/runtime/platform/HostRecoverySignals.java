package com.nice.mm.runtime.platform;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** One runtime-owned host lifecycle subscription; no polling, tasks or page retention. */
public final class HostRecoverySignals implements Application.ActivityLifecycleCallbacks, AutoCloseable {
    private final Application application;
    private final BooleanSupplier needed;
    private final Runnable refresh;
    private volatile boolean closed;
    private HostRecoverySignals(Application application, BooleanSupplier needed, Runnable refresh) {
        this.application = Objects.requireNonNull(application);
        this.needed = Objects.requireNonNull(needed);
        this.refresh = Objects.requireNonNull(refresh);
    }
    public static HostRecoverySignals open(Application application, BooleanSupplier needed, Runnable refresh) {
        HostRecoverySignals signals = new HostRecoverySignals(application, needed, refresh);
        try { application.registerActivityLifecycleCallbacks(signals); }
        catch (RuntimeException | Error failure) {
            signals.closed = true;
            try { application.unregisterActivityLifecycleCallbacks(signals); }
            catch (RuntimeException | Error ignored) { }
            throw failure;
        }
        return signals;
    }
    @Override public void onActivityResumed(Activity activity) {
        if (!closed && needed.getAsBoolean()) refresh.run();
    }
    @Override public void close() {
        closed = true;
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
