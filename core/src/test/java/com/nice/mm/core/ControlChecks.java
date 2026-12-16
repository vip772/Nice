package com.nice.mm.core;

import com.nice.mm.core.lifecycle.ControlScheduler;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class ControlChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    private static void await(CountDownLatch latch) {
        try { check(latch.await(3, TimeUnit.SECONDS)); }
        catch (InterruptedException failure) { throw new AssertionError(failure); }
    }
    public static void main(String[] args) throws Exception {
        check(!ControlScheduler.isControlThread());
        List<Integer> order = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger errors = new AtomicInteger(), cleanup = new AtomicInteger();
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        ControlScheduler control = new ControlScheduler(2, () -> {
            check(ControlScheduler.isControlThread());
            order.add(5); cleanup.incrementAndGet();
        }, failure -> errors.incrementAndGet());
        try {
            control.submit(null, () -> { check(ControlScheduler.isControlThread()); entered.countDown(); await(release); order.add(0); });
            await(entered);
            control.submit(null, () -> order.add(1));
            control.submit(null, () -> { order.add(2); throw new IllegalStateException(); });
            boolean rejected = false;
            try { control.submit(null, () -> { throw new AssertionError(); }); }
            catch (RejectedExecutionException expected) { rejected = true; }
            check(rejected);
            control.submit("refresh", () -> order.add(3));
            for (int i = 0; i < 10000; i++) control.submit("refresh", () -> { throw new AssertionError(); });
            control.submit("diagnostic", () -> order.add(4));
            check(control.pendingCount() == 4);
            control.close(); control.close();
            check(cleanup.get() == 0);
            rejected = false;
            try { control.submit("refresh", () -> {}); }
            catch (RejectedExecutionException expected) { rejected = true; }
            check(rejected);
        } finally { release.countDown(); control.close(); }
        check(control.awaitTermination(3, TimeUnit.SECONDS));
        check(order.equals(Arrays.asList(0,1,2,3,4,5)) && errors.get() == 1 && cleanup.get() == 1);
        check(!ControlScheduler.isControlThread());
        AtomicInteger afterError = new AtomicInteger(), errorReports = new AtomicInteger();
        CountDownLatch errorDone = new CountDownLatch(1);
        ControlScheduler errorIsolation = new ControlScheduler(2, afterError::incrementAndGet,
                failure -> { errorReports.incrementAndGet(); throw new AssertionError("diagnostic failure"); });
        errorIsolation.submit(null, () -> { throw new AssertionError("accepted command linkage"); });
        errorIsolation.submit(null, () -> { afterError.incrementAndGet(); errorDone.countDown(); });
        check(errorDone.await(3, TimeUnit.SECONDS));
        errorIsolation.close();
        check(errorIsolation.awaitTermination(3, TimeUnit.SECONDS));
        check(afterError.get() == 2 && errorReports.get() == 1 && errorIsolation.pendingCount() == 0);
        for (int i = 0; i < 100; i++) {
            AtomicInteger count = new AtomicInteger();
            ControlScheduler idle = new ControlScheduler(1, count::incrementAndGet, failure -> {});
            idle.submit("refresh", () -> { idle.submit("refresh", count::incrementAndGet); });
            CountDownLatch barrier = new CountDownLatch(1);
            idle.submit(null, barrier::countDown);
            await(barrier);
            idle.close();
            check(idle.awaitTermination(3, TimeUnit.SECONDS) && count.get() == 2);
        }
        System.out.println("PASS: full control mailbox, reserved refresh/close, FIFO, coalescing, explicit rejection, failure isolation, reentrant refresh, idle close");
    }
}
