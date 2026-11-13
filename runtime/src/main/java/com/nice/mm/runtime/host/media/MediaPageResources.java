package com.nice.mm.runtime.host.media;

import android.os.Handler;
import android.os.Looper;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.KeyedCallbacks;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

/** Dedicated bounded main-thread lane; no extra thread and no idle polling. */
final class MediaPageResources implements DeferredCleanup {
    private static final ResourceBudget QUEUE = new ResourceBudget(Map.of("auto_view_original", 8L));
    private static final ResourceBudget CLEANUP = new ResourceBudget(Map.of("auto_view_original", 2L));
    private final KeyedCallbacks main, cleanup;
    private final FeatureContext context;
    private volatile boolean closed;
    MediaPageResources(FeatureContext context) throws Exception {
        this.context = context;
        Handler handler = new Handler(Looper.getMainLooper());
        KeyedCallbacks.Dispatcher dispatcher = new KeyedCallbacks.Dispatcher() {
            public boolean enqueue(Runnable action, long delay) { return handler.postDelayed(action, delay); }
            public void remove(Runnable action) { handler.removeCallbacks(action); }
        };
        main = new KeyedCallbacks(dispatcher, QUEUE, context.id(), 8, this::active, context::report);
        cleanup = new KeyedCallbacks(dispatcher, CLEANUP, context.id(), 2, () -> true, context::report);
        context.own(this);
    }
    boolean active() { return !closed && context.isActive(); }
    boolean post(String key, long delay, Runnable action) { return active() && main.post(key, delay, action); }
    void cancel(String key) { main.cancel(key); }
    void cleanup(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) action.run();
        else if (!cleanup.post("media-detach", 0, action)) throw new RejectedExecutionException("Media cleanup capacity");
    }
    @Override public void close() { closed = true; main.close(); }
    @Override public boolean cleanupComplete() { return main.outstandingCount() == 0 && cleanup.outstandingCount() == 0; }
}