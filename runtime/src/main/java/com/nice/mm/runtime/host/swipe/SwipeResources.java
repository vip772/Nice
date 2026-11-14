package com.nice.mm.runtime.host.swipe;

import android.os.Handler;
import android.os.Looper;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.KeyedCallbacks;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.util.concurrent.RejectedExecutionException;

/** Dedicated cross-generation callback partitions; no polling, private executor or blocking UI wait. */
final class SwipeResources implements DeferredCleanup {
    private static final ResourceBudget MAIN = new ResourceBudget(16, 8, 2);
    private static final ResourceBudget CLEANUP = new ResourceBudget(4, 2, 2);
    private final FeatureContext context;
    private final KeyedCallbacks main;
    private final KeyedCallbacks cleanup;
    private volatile boolean closed;

    SwipeResources(FeatureContext context) throws Exception {
        this.context = context;
        Handler handler = new Handler(Looper.getMainLooper());
        KeyedCallbacks.Dispatcher dispatcher = new KeyedCallbacks.Dispatcher() {
            public boolean enqueue(Runnable action, long delay) { return handler.postDelayed(action, delay); }
            public void remove(Runnable action) { handler.removeCallbacks(action); }
        };
        main = new KeyedCallbacks(dispatcher, MAIN, context.id(), 8, this::isActive, context::report);
        cleanup = new KeyedCallbacks(dispatcher, CLEANUP, context.id(), 2, () -> true, context::report);
        context.<String, SwipeResources>cache().put("swipe-runtime-envelope", this, 4L * 1024 * 1024);
        context.own(this);
    }
    boolean isClosed() { return !isActive(); }
    boolean isActive() { return !closed && context.isActive(); }
    boolean post(String key, Runnable action) { return postDelayed(key, 0, action); }
    boolean postDelayed(String key, long delay, Runnable action) {
        return isActive() && main.post(key, delay, action);
    }
    void cancel(String key) { main.cancel(key); }
    void execute(Runnable action) { context.submit(action); }
    void cleanup(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) action.run();
        else if (!cleanup.post("swipe-ui-cleanup", 0, action))
            throw new RejectedExecutionException("Swipe cleanup capacity");
    }
    @Override public void close() { closed = true; main.close(); }
    @Override public boolean cleanupComplete() { return main.outstandingCount() == 0 && cleanup.outstandingCount() == 0; }
}
