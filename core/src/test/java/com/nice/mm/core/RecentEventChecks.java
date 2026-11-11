package com.nice.mm.core;
import com.nice.mm.core.lifecycle.RecentEventWindow;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
public final class RecentEventChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var window = new RecentEventWindow(2, 500);
        check(!window.duplicate("a", 1000));
        check(window.duplicate("a", 1200));
        check(!window.duplicate("b", 1200));
        check(!window.duplicate("c", 1200));
        check(window.duplicate("a", 1300));
        check(!window.duplicate("c", 1800));
        check(window.duplicate("c", 1801));
        check(!window.duplicate("c", 100));
        window.close(); window.close();
        check(window.duplicate("late", 10000));
        var concurrent = new RecentEventWindow(20, 500);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger admitted = new AtomicInteger();
        Thread[] workers = new Thread[16];
        for (int i = 0; i < workers.length; i++) {
            workers[i] = new Thread(() -> {
                try { start.await(); } catch (InterruptedException error) { throw new AssertionError(error); }
                if (!concurrent.duplicate("same", 1000)) admitted.incrementAndGet();
            });
            workers[i].start();
        }
        start.countDown();
        for (Thread worker : workers) worker.join();
        check(admitted.get() == 1);
        concurrent.close();
        System.out.println("PASS: recent-event expiry, saturation admission, monotonic clock and concurrent duplicate exclusion");
    }
}