package com.nice.mm.runtime.host.profile;

import android.os.Handler;
import android.os.Looper;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.KeyedCallbacks;
import com.nice.mm.core.lifecycle.ResourceBudget;

import java.util.ArrayDeque;
import java.util.concurrent.RejectedExecutionException;

/** One bounded serial worker lane and main queue, owned by a Nice enable generation. */
public final class ProfileResources implements DeferredCleanup {
    private static final ResourceBudget MAIN_BUDGET = new ResourceBudget(64, 32, 2);
    private final FeatureContext context;
    // Separate adapter partition: queued/running captures remain charged until actual exit,
    // including when the feature generation's ordinary caches have already closed.
    private static final ResourceBudget WORK_BYTES =
            new ResourceBudget(2 * 1024 * 1024, 2 * 1024 * 1024, 1);

    private record Work(Runnable action, AutoCloseable permit) {}

    private final ArrayDeque<Work> work = new ArrayDeque<>();
    private static final ResourceBudget CLEANUP_BUDGET = new ResourceBudget(4, 4, 1);
    private final KeyedCallbacks main;
    private final KeyedCallbacks cleanup;
    private volatile boolean uiClosed;
    private boolean draining;
    private int running;
    private volatile boolean closed;
    private boolean reported;

    public ProfileResources(FeatureContext context) throws Exception {
        this.context = context;
        context.<String, ProfileResources>cache()
                .put("profile-runtime-overhead", this, 1536L * 1024);
        Handler handler = new Handler(Looper.getMainLooper());
        main =
                new KeyedCallbacks(
                        new KeyedCallbacks.Dispatcher() {
                            public boolean enqueue(Runnable action, long delay) {
                                return handler.postDelayed(action, delay);
                            }

                            public void remove(Runnable action) {
                                handler.removeCallbacks(action);
                            }
                        },
                        MAIN_BUDGET,
                        context.id(),
                        32,
                        this::isActive,
                        context::report);
        cleanup =
                new KeyedCallbacks(
                        new KeyedCallbacks.Dispatcher() {
                            public boolean enqueue(Runnable action, long delay) {
                                return handler.postDelayed(action, delay);
                            }

                            public void remove(Runnable action) {
                                handler.removeCallbacks(action);
                            }
                        },
                        CLEANUP_BUDGET,
                        context.id(),
                        4,
                        () -> true,
                        context::report);
        context.own(this);
    }

    public boolean isActive() {
        return !closed && context.isActive();
    }

    public void execute(Runnable action, long bytes) {
        Work next =
                new Work(
                        java.util.Objects.requireNonNull(action),
                        WORK_BYTES.reserve(context.id(), Math.max(512, bytes)));
        synchronized (work) {
            if (!isActive() || work.size() >= 16) {
                release(next);
                throw new RejectedExecutionException("Profile work capacity");
            }
            work.addLast(next);
            if (draining) return;
            draining = true;
        }
        try {
            context.submit(this::drain);
        } catch (RuntimeException rejected) {
            synchronized (work) {
                draining = false;
                discardQueued();
            }
            throw rejected;
        }
    }

    public void execute(Runnable action) {
        execute(action, 512);
    }

    private void release(Work item) {
        try {
            item.permit().close();
        } catch (Exception failure) {
            report(failure);
        }
    }

    private void discardQueued() {
        Work item;
        while ((item = work.pollFirst()) != null) release(item);
    }

    private void drain() {
        synchronized (work) {
            running++;
        }
        try {
            while (true) {
                Work item;
                synchronized (work) {
                    if (!isActive()) discardQueued();
                    item = work.pollFirst();
                    if (item == null) {
                        draining = false;
                        return;
                    }
                }
                try {
                    if (isActive()) item.action().run();
                } catch (Throwable failure) {
                    report(failure);
                } finally {
                    release(item);
                }
            }
        } finally {
            synchronized (work) {
                running--;
            }
        }
    }

    public boolean post(String key, long delay, Runnable action) {
        return isActive() && main.post(key, delay, action);
    }

    public void cleanup(String key, Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) action.run();
        else if (!cleanup.post(key, 0, action))
            throw new RejectedExecutionException("Profile UI cleanup unavailable");
    }

    public void cancel(String key) {
        main.cancel(key);
    }

    public void report(Throwable failure) {
        if (isActive()) context.report(failure);
    }

    public synchronized void reportStage() {
        if (reported || !isActive()) return;
        reported = true;
        context.report(new IllegalStateException("Profile data unavailable"));
    }

    @Override
    public void close() {
        closed = true;
        synchronized (work) {
            discardQueued();
        }
        main.close();
        if (!uiClosed) cleanup("resources-closed", () -> uiClosed = true);
    }

    @Override
    public boolean cleanupComplete() {
        synchronized (work) {
            return running == 0 && uiClosed && cleanup.pendingCount() == 0;
        }
    }
}
