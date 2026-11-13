package com.nice.mm.runtime.host.message;

import android.os.Handler;
import android.os.Looper;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.KeyedCallbacks;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.util.concurrent.RejectedExecutionException;

public final class MessageResources implements DeferredCleanup {
    private static final ResourceBudget QUEUE = new ResourceBudget(32, 16, 2);
    private static final ResourceBudget CLEANUP = new ResourceBudget(4, 2, 2);
    private final FeatureContext context;
    private final KeyedCallbacks main, cleanup;
    private volatile boolean closed;
    public MessageResources(FeatureContext context) throws Exception {
        this.context = context;
        Handler handler = new Handler(Looper.getMainLooper());
        KeyedCallbacks.Dispatcher dispatcher = new KeyedCallbacks.Dispatcher() {
            public boolean enqueue(Runnable action, long delay) { return handler.postDelayed(action, delay); }
            public void remove(Runnable action) { handler.removeCallbacks(action); }
        };
        main = new KeyedCallbacks(dispatcher, QUEUE, context.id(), 16, this::isActive, context::report);
        cleanup = new KeyedCallbacks(dispatcher, CLEANUP, context.id(), 2, () -> true, context::report);
        context.<String, MessageResources>cache().put("message-runtime-overhead", this, 2L * 1024 * 1024);
        context.own(this);
    }
    public boolean isActive() { return !closed && context.isActive(); }
    public boolean post(String key, Runnable action) { return isActive() && main.post(key, 0, action); }
    public boolean postDelayed(String key, long delay, Runnable action) { return isActive() && main.post(key, delay, action); }
    public void cleanup(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) action.run();
        else if (!cleanup.post("message-detach", 0, action)) throw new RejectedExecutionException("Message cleanup capacity");
    }
    public void cancel(String key) { main.cancel(key); }
    public void execute(Runnable action) { context.submit(action); }
    @Override public void close() { closed = true; main.close(); }
    @Override public boolean cleanupComplete() { return cleanup.pendingCount() == 0; }
}
