package com.nice.mm.runtime.plugin;

import android.os.Handler;
import bsh.BshMethod;
import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Supplier;

/** One generation's PL UI timers; dispatch continues only on expiry or interpreter unlock. */
final class PlDelayQueue {
    static final int CAPACITY = 128;
    private final PluginOwner owner;
    private final Handler main;
    private final Set<Timer> pending = new LinkedHashSet<>();
    private final ArrayDeque<Timer> ready = new ArrayDeque<>();
    private final Runnable drain = this::drainOne;
    private final Runnable wake = this::interpreterReleased;
    private final Supplier<BshMethod> take = this::takeReady;
    private boolean posted, waiting, closed;
    private long capacityReportAt;

    PlDelayQueue(PluginOwner owner, Handler main) {
        this.owner = owner;
        this.main = main;
    }

    synchronized RuntimeException schedule(long millis, BshMethod callback) {
        if (closed) return null;
        if (pending.size() == CAPACITY) {
            long now = System.nanoTime();
            if (capacityReportAt != 0 && now - capacityReportAt < 10_000_000_000L) return null;
            capacityReportAt = now;
            return new RejectedExecutionException("PL delay capacity");
        }
        Timer timer = new Timer(callback);
        pending.add(timer);
        boolean accepted = false;
        try {
            accepted = main.postDelayed(timer, millis);
            if (accepted) return null;
            return new RejectedExecutionException("PL delay rejected");
        } catch (RuntimeException failure) {
            return failure;
        } finally {
            if (!accepted) { pending.remove(timer); timer.callback = null; }
        }
    }

    void kick() {
        synchronized (this) {
            if (closed || posted || waiting || ready.isEmpty() || !owner.active() || !owner.state().equals("RUNNING")) return;
            posted = true;
            try {
                if (main.post(drain)) return;
            } catch (RuntimeException rejected) { /* Same rollback as a stopped Handler. */ }
            posted = false;
            while (!ready.isEmpty()) {
                Timer timer = ready.removeFirst();
                pending.remove(timer);
                timer.callback = null;
            }
        }
        if (owner.active()) owner.feature.report(new RejectedExecutionException("PL delay dispatch rejected"));
    }

    private void drainOne() {
        synchronized (this) {
            posted = false;
            if (closed || waiting || ready.isEmpty()) return;
            waiting = true;
        }
        boolean busy = false;
        try { busy = !owner.tryRunPlDelay(take, wake); }
        catch (Throwable failure) { if (owner.active()) owner.feature.report(failure); }
        finally { if (!busy) interpreterReleased(); }
    }

    private void interpreterReleased() {
        synchronized (this) { waiting = false; }
        kick();
    }

    private synchronized BshMethod takeReady() {
        if (closed || !owner.active() || ready.isEmpty()) return null;
        Timer timer = ready.removeFirst();
        pending.remove(timer);
        BshMethod callback = timer.callback;
        timer.callback = null;
        return callback;
    }

    synchronized int size() { return pending.size(); }

    synchronized void close() {
        closed = true;
        // The owner also purges the dedicated Handler; a dequeued Timer cannot retain its closure.
        for (Timer timer : pending) timer.callback = null;
        pending.clear();
        ready.clear();
    }

    private final class Timer implements Runnable {
        private BshMethod callback;
        private boolean due;
        Timer(BshMethod callback) { this.callback = callback; }
        public void run() {
            synchronized (PlDelayQueue.this) {
                if (closed || due || !pending.contains(this)) return;
                due = true;
                ready.addLast(this);
            }
            kick();
        }
    }
}
