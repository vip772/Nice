package com.nice.mm.runtime.host.customnotification;

import android.os.Handler;
import android.os.Looper;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.KeyedCallbacks;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.util.concurrent.RejectedExecutionException;

/** Notification-only callback partition; old generations remain charged until callbacks exit. */
final class CustomNotificationMainQueue implements DeferredCleanup {
    private static final ResourceBudget BUDGET = new ResourceBudget(160, 160, 1);
    private final KeyedCallbacks callbacks;
    CustomNotificationMainQueue(FeatureContext feature) throws Exception {
        Handler handler = new Handler(Looper.getMainLooper());
        callbacks = new KeyedCallbacks(new KeyedCallbacks.Dispatcher() {
            public boolean enqueue(Runnable action, long delay) { return handler.postDelayed(action, delay); }
            public void remove(Runnable action) { handler.removeCallbacks(action); }
        }, BUDGET, feature.id(), 160, feature::isActive, feature::report);
        feature.own(this);
    }
    boolean post(String key, long delay, Runnable action) { return callbacks.post(key, delay, action); }
    void requirePost(String key, long delay, Runnable action) {
        if (!post(key, delay, action)) throw new RejectedExecutionException("Notification callback capacity");
    }
    void cancel(String key) { callbacks.cancel(key); }
    public void close() { callbacks.close(); }
    public boolean cleanupComplete() { return callbacks.outstandingCount() == 0; }
}
