package com.nice.mm.core.lifecycle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Keyed, bounded platform callbacks. Running work keeps its reservation until actual exit. */
public final class KeyedCallbacks implements AutoCloseable {
    /** enqueue must queue asynchronously, never invoke the callback inline. */
    public interface Dispatcher {
        boolean enqueue(Runnable callback, long delayMillis);
        void remove(Runnable callback);
    }
    private final Dispatcher dispatcher;
    private final ResourceBudget budget;
    private final String owner;
    private final BooleanSupplier active;
    private final Consumer<Throwable> errors;
    private final Map<String, Posting> pending = new HashMap<>();
    private final int capacity;
    private boolean closed;
    private int runningCount;

    public KeyedCallbacks(Dispatcher dispatcher, ResourceBudget budget, String owner, int capacity,
                          BooleanSupplier active, Consumer<Throwable> errors) {
        if (capacity < 1) throw new IllegalArgumentException("Invalid callback capacity");
        this.dispatcher = Objects.requireNonNull(dispatcher);
        this.budget = Objects.requireNonNull(budget);
        this.owner = Objects.requireNonNull(owner);
        this.active = Objects.requireNonNull(active);
        this.errors = Objects.requireNonNull(errors);
        this.capacity = capacity;
    }
    /** Same key replaces only queued work; it never interrupts an already running host call. */
    public synchronized boolean post(String key, long delayMillis, Runnable action) {
        Objects.requireNonNull(key); Objects.requireNonNull(action);
        if (closed || !active.getAsBoolean()) return false;
        cancel(key);
        if (pending.size() >= capacity) {
            report(new RejectedExecutionException("Callback capacity exceeded"));
            return false;
        }
        AutoCloseable permit;
        try { permit = budget.reserve(owner, 1); }
        catch (RejectedExecutionException failure) { report(failure); return false; }
        Posting posting = new Posting(key, action, permit);
        pending.put(key, posting);
        try {
            if (dispatcher.enqueue(posting, Math.max(0, delayMillis))) return true;
            report(new RejectedExecutionException("Platform queue rejected callback"));
        } catch (RuntimeException failure) { report(failure); }
        pending.remove(key);
        posting.discard();
        return false;
    }
    public synchronized void cancel(String key) {
        Posting previous = pending.remove(key);
        if (previous == null) return;
        // Drain captures even when the platform refuses to remove its stale Runnable.
        previous.discard();
        try { dispatcher.remove(previous); } catch (RuntimeException failure) { report(failure); }
    }
    public synchronized int pendingCount() { return pending.size(); }
    public synchronized int outstandingCount() { return pending.size() + runningCount; }
    public synchronized boolean isClosed() { return closed; }
    @Override public void close() {
        ArrayList<Posting> dropped;
        synchronized (this) {
            if (closed) return;
            closed = true;
            dropped = new ArrayList<>(pending.values());
            pending.clear();
            for (Posting posting : dropped) posting.discard();
        }
        for (Posting posting : dropped) {
            try { dispatcher.remove(posting); } catch (RuntimeException failure) { report(failure); }
        }
    }
    private void report(Throwable failure) {
        try { errors.accept(failure); } catch (RuntimeException ignored) { /* isolate reporting */ }
    }
    private final class Posting implements Runnable {
        private final String key;
        private Runnable action;
        private AutoCloseable permit;
        private boolean running;
        Posting(String key, Runnable action, AutoCloseable permit) {
            this.key = key; this.action = action; this.permit = permit;
        }
        void discard() { action = null; if (!running) release(); }
        void release() {
            AutoCloseable previous = permit; permit = null;
            if (previous != null) {
                try { previous.close(); } catch (Exception failure) { report(failure); }
            }
        }
        @Override public void run() {
            Runnable claimed;
            synchronized (KeyedCallbacks.this) {
                if (closed || !active.getAsBoolean() || pending.get(key) != this) {
                    if (pending.get(key) == this) pending.remove(key);
                    discard();
                    return;
                }
                pending.remove(key);
                claimed = action; action = null; running = true; runningCount++;
            }
            try {
                if (claimed != null && active.getAsBoolean()) claimed.run();
            } catch (RuntimeException failure) { report(failure); }
            finally { synchronized (KeyedCallbacks.this) { running = false; runningCount--; release(); } }
        }
    }
}
