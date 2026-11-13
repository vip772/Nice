package com.nice.mm.core;

import com.nice.mm.core.lifecycle.KeyedCallbacks;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** Exercises stale platform callbacks, queue rejection and old-generation in-flight ownership. */
public final class KeyedCallbackChecks {
    private static void check(boolean condition) { if (!condition) throw new AssertionError(); }
    private static final class Queue implements KeyedCallbacks.Dispatcher {
        final List<Runnable> queued = new ArrayList<>();
        boolean refuse, throwEnqueue, throwRemove;
        long delay;
        @Override public boolean enqueue(Runnable callback, long delayMillis) {
            delay = delayMillis;
            if (throwEnqueue) throw new IllegalStateException("enqueue");
            if (refuse) return false;
            queued.add(callback); return true;
        }
        @Override public void remove(Runnable callback) {
            if (throwRemove) throw new IllegalStateException("remove");
            queued.remove(callback);
        }
    }
    public static void main(String[] args) throws Exception {
        ResourceBudget budget = new ResourceBudget(2, 2, 1);
        Queue platform = new Queue();
        AtomicBoolean active = new AtomicBoolean(true);
        AtomicInteger calls = new AtomicInteger(), errors = new AtomicInteger();
        KeyedCallbacks owner = new KeyedCallbacks(platform, budget, "payment", 2, active::get,
                failure -> errors.incrementAndGet());
        check(owner.post("same", -5, calls::incrementAndGet));
        check(platform.delay == 0);
        Runnable stale = platform.queued.get(0);
        check(owner.post("same", 42, () -> calls.addAndGet(10)));
        check(platform.delay == 42 && budget.used() == 1 && owner.pendingCount() == 1);
        stale.run(); check(calls.get() == 0 && budget.used() == 1);
        platform.queued.get(0).run(); check(calls.get() == 10 && budget.used() == 0);
        platform.queued.clear();
        platform.refuse = true;
        check(!owner.post("rejected", 0, calls::incrementAndGet));
        check(budget.used() == 0 && owner.pendingCount() == 0);
        platform.refuse = false; platform.throwEnqueue = true;
        check(!owner.post("throw", 0, calls::incrementAndGet));
        check(budget.used() == 0); platform.throwEnqueue = false;
        check(owner.post("one", 0, calls::incrementAndGet));
        check(owner.post("two", 0, calls::incrementAndGet));
        check(!owner.post("three", 0, calls::incrementAndGet));
        platform.throwRemove = true;
        owner.cancel("one");
        stale = platform.queued.get(0); stale.run();
        check(calls.get() == 10 && budget.used() == 1);
        active.set(false);
        platform.queued.get(1).run(); check(calls.get() == 10 && budget.used() == 0);
        owner.close(); owner.close();
        check(!owner.post("late", 0, calls::incrementAndGet));
        check(errors.get() == 4);

        // Closing cannot free a reservation still used by an executing host call.
        ResourceBudget shared = new ResourceBudget(1, 1, 1);
        Queue firstQueue = new Queue(), nextQueue = new Queue();
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        KeyedCallbacks first = new KeyedCallbacks(firstQueue, shared, "payment", 1, () -> true, failure -> {});
        KeyedCallbacks next = new KeyedCallbacks(nextQueue, shared, "payment", 1, () -> true, failure -> {});
        check(first.post("running", 0, () -> {
            entered.countDown();
            try { if (!release.await(3, TimeUnit.SECONDS)) throw new AssertionError(); }
            catch (InterruptedException failure) { throw new AssertionError(failure); }
        }));
        Thread worker = new Thread(firstQueue.queued.get(0));
        worker.start();
        try {
            check(entered.await(3, TimeUnit.SECONDS));
            check(first.pendingCount() == 0 && first.outstandingCount() == 1);
            firstQueue.queued.get(0).run(); check(shared.used() == 1);
            first.close(); check(shared.used() == 1 && first.outstandingCount() == 1);
            check(!next.post("new", 0, calls::incrementAndGet));
        } finally { release.countDown(); worker.join(3000); }
        check(!worker.isAlive() && shared.used() == 0 && first.outstandingCount() == 0);
        check(next.post("new", 0, () -> { throw new IllegalStateException("callback"); }));
        nextQueue.queued.get(0).run(); check(shared.used() == 0);
        next.close();
        System.out.println("PASS: keyed callbacks replacement, rejection, stale callbacks, cleanup and running-generation budget");
    }
}
