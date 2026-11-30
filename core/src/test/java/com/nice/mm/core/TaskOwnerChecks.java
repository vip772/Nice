package com.nice.mm.core;

import com.nice.mm.core.lifecycle.SharedTasks;
import com.nice.mm.core.lifecycle.TaskOwner;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Deterministic executor handoff plus real-worker cancellation and generation ownership. */
public final class TaskOwnerChecks {
    private static void check(boolean value, String description) {
        if (!value) throw new AssertionError("TaskOwner: " + description);
    }
    private static void await(CountDownLatch latch, String description) throws InterruptedException {
        check(latch.await(5, TimeUnit.SECONDS), description);
    }
    private static void refuses(Runnable action, String description) {
        try { action.run(); }
        catch (RejectedExecutionException expected) { return; }
        throw new AssertionError("TaskOwner: " + description);
    }
    private static void hold(CountDownLatch latch) {
        boolean interrupted = false;
        for (;;) {
            try { latch.await(); break; }
            catch (InterruptedException ignored) { interrupted = true; }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }
    private static void stop(ThreadPoolExecutor executor) throws InterruptedException {
        executor.shutdownNow();
        check(executor.awaitTermination(5, TimeUnit.SECONDS), "executor terminates");
    }

    /**
     * Explicit scheduling boundary: removing the first cancelled task immediately hands the next
     * queued task to a worker, before close() can reach it. No assumptions about HashSet order.
     */
    private static final class HandoffExecutor extends ThreadPoolExecutor {
        private boolean handedOff;
        HandoffExecutor() {
            super(1, 1, 1, TimeUnit.SECONDS, new ArrayBlockingQueue<>(2));
        }
        @Override public void execute(Runnable action) {
            if (!getQueue().offer(action)) throw new RejectedExecutionException();
        }
        @Override public boolean remove(Runnable cancelled) {
            boolean removed = super.remove(cancelled);
            if (!handedOff) {
                handedOff = true;
                Runnable next = getQueue().poll();
                if (next != null) next.run();
            }
            return removed;
        }
    }

    private static void closeHandoff(int rounds) throws Exception {
        for (int round = 0; round < rounds; round++) {
            HandoffExecutor executor = new HandoffExecutor();
            AtomicInteger work = new AtomicInteger(), errors = new AtomicInteger();
            TaskOwner owner = new TaskOwner(executor, 2, ignored -> errors.incrementAndGet());
            try {
                Future<?> first = owner.submit(work::incrementAndGet);
                Future<?> second = owner.submit(work::incrementAndGet);
                owner.close();
                check(work.get() == 0, "close must block a dequeued task before cancelling its snapshot entry");
                check(first.isCancelled() && second.isCancelled(), "both unclaimed futures are cancelled");
                check(errors.get() == 0 && owner.size() == 0 && executor.getQueue().isEmpty(),
                        "handoff releases queued ownership without executing or reporting work");
                owner.close();
                refuses(() -> owner.submit(work::incrementAndGet), "closed owner rejects submission");
            } finally { owner.close(); stop(executor); }
        }
        System.out.println("PASS " + rounds + " deterministic close/cancel handoffs: no queued work after close, both futures cancelled, zero queue/owner residue");
    }

    private static void dequeuedBeforeRun() throws Exception {
        CountDownLatch dequeued = new CountDownLatch(1), release = new CountDownLatch(1);
        ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 1, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(2)) {
            @Override protected void beforeExecute(Thread thread, Runnable task) {
                dequeued.countDown(); hold(release);
            }
        };
        AtomicInteger bodies = new AtomicInteger();
        TaskOwner owner = new TaskOwner(executor, 1, failure -> { throw new AssertionError(failure); });
        try {
            Future<?> task = owner.submit(bodies::incrementAndGet);
            await(dequeued, "worker dequeues task before run");
            owner.close();
            check(task.isCancelled() && owner.size() == 0, "unclaimed task can release its permit while dequeued");
            release.countDown();
            executor.submit(() -> { }).get(5, TimeUnit.SECONDS);
            check(bodies.get() == 0, "late executor call cannot execute cancelled body");
        } finally { release.countDown(); owner.close(); stop(executor); }
        System.out.println("PASS real executor dequeue-before-run: cancellation releases unclaimed task, late run executes no body");
    }

    private static void runningAndOtherOwner() throws Exception {
        SharedTasks pool = new SharedTasks(1, 2, 2);
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        AtomicInteger forbidden = new AtomicInteger(), otherBodies = new AtomicInteger();
        TaskOwner owner = pool.open("first", 2, failure -> { throw new AssertionError(failure); });
        TaskOwner other = pool.open("other", 1, failure -> { throw new AssertionError(failure); });
        try {
            Future<?> running = owner.submit(() -> { entered.countDown(); hold(release); });
            await(entered, "non-cooperative body starts");
            Future<?> queued = owner.submit(forbidden::incrementAndGet);
            Future<?> independent = other.submit(otherBodies::incrementAndGet);
            owner.close();
            check(running.isCancelled() && queued.isCancelled() && owner.size() == 1,
                    "cancelled running work remains charged until real exit");
            check(pool.queued() == 1 && !independent.isCancelled(), "other owner queue and future are retained");
            refuses(() -> pool.open("first", 1, ignored -> { }), "reopen cannot evade live old-generation work");
            release.countDown();
            independent.get(5, TimeUnit.SECONDS);
            check(owner.size() == 0 && forbidden.get() == 0 && otherBodies.get() == 1,
                    "actual exit releases old generation and native queue proceeds independently");
            TaskOwner reopened = pool.open("first", 1, ignored -> { });
            reopened.submit(otherBodies::incrementAndGet).get(5, TimeUnit.SECONDS);
            reopened.close();
        } finally {
            release.countDown(); pool.close();
            check(pool.awaitTermination(5, TimeUnit.SECONDS), "shared pool terminates");
        }
        System.out.println("PASS non-cooperative running work retains charge/reopen gate; queued cancellation does not cancel independent owner");
    }

    private static void completionBeforeRunExit() throws Exception {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 1, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(2));
        CountDownLatch reporting = new CountDownLatch(1), release = new CountDownLatch(1);
        RuntimeException failure = new IllegalStateException("test failure");
        AtomicReference<Throwable> observed = new AtomicReference<>();
        AtomicInteger exits = new AtomicInteger();
        TaskOwner owner = new TaskOwner(executor, 1, error -> {
            observed.set(error); reporting.countDown(); hold(release);
        });
        try {
            Future<?> task = owner.submit(() -> { throw failure; }, () -> {
                check(!Thread.holdsLock(owner) && owner.size() == 0, "failed work notifies only after error reporting and release");
                exits.incrementAndGet();
            });
            await(reporting, "exception completion enters reporting");
            try { task.get(5, TimeUnit.SECONDS); throw new AssertionError("task failure missing"); }
            catch (ExecutionException expected) { check(expected.getCause() == failure, "future retains original error"); }
            owner.close();
            check(task.isDone() && !task.isCancelled() && owner.size() == 1 && observed.get() == failure && exits.get() == 0,
                    "completed future cannot free or notify still-running error-report cleanup");
            release.countDown(); executor.submit(() -> { }).get(5, TimeUnit.SECONDS);
            check(owner.size() == 0 && exits.get() == 1, "finally releases and notifies only after reporting returns");
        } finally { release.countDown(); owner.close(); stop(executor); }
        System.out.println("PASS Future completion before run-finally retains task ownership and original failure");
    }

    private static void selfCloseAndRejection() throws Exception {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 1, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(2));
        CountDownLatch entered = new CountDownLatch(1), proceed = new CountDownLatch(1);
        CountDownLatch closed = new CountDownLatch(1), release = new CountDownLatch(1);
        AtomicInteger bodies = new AtomicInteger();
        TaskOwner owner = new TaskOwner(executor, 2, ignored -> { });
        try {
            Future<?> running = owner.submit(() -> {
                entered.countDown(); hold(proceed); owner.close(); closed.countDown(); hold(release);
            });
            await(entered, "self-closing body starts");
            Future<?> queued = owner.submit(bodies::incrementAndGet);
            proceed.countDown(); await(closed, "self-close returns without deadlock");
            check(running.isCancelled() && queued.isCancelled() && owner.size() == 1,
                    "self-close cancels pending tasks and retains live body");
            release.countDown(); executor.submit(() -> { }).get(5, TimeUnit.SECONDS);
            check(bodies.get() == 0 && owner.size() == 0, "self-closing generation eventually drains");
            executor.shutdown();
            TaskOwner rejected = new TaskOwner(executor, 1, ignored -> { });
            refuses(() -> rejected.submit(bodies::incrementAndGet), "executor rejection remains explicit");
            check(rejected.size() == 0, "rejected task releases reserved ownership");
            rejected.close();
        } finally { proceed.countDown(); release.countDown(); owner.close(); stop(executor); }
        System.out.println("PASS task self-close and executor rejection: no deadlock, queued body blocked, no leaked reservation");
    }

    private static void exitNotificationAfterRelease() throws Exception {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 1, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(2));
        ConcurrentLinkedQueue<Throwable> failures = new ConcurrentLinkedQueue<>();
        TaskOwner owner = new TaskOwner(executor, 1, failures::add);
        CountDownLatch notified = new CountDownLatch(1);
        AtomicInteger bodies = new AtomicInteger(), exits = new AtomicInteger();
        AtomicReference<Future<?>> next = new AtomicReference<>();
        try {
            owner.submit(bodies::incrementAndGet, () -> {
                try {
                    check(!Thread.holdsLock(owner), "exit notification runs outside owner lock");
                    check(owner.size() == 0, "exit notification observes returned capacity");
                    exits.incrementAndGet();
                    next.set(owner.submit(bodies::incrementAndGet));
                } finally { notified.countDown(); }
            }).get(5, TimeUnit.SECONDS);
            await(notified, "successful task notifies actual exit");
            check(next.get() != null, "exit callback can synchronously admit replacement at capacity one");
            next.get().get(5, TimeUnit.SECONDS);
            executor.submit(() -> { }).get(5, TimeUnit.SECONDS);
            check(exits.get() == 1 && bodies.get() == 2 && failures.isEmpty(),
                    "normal exit reports exactly once and preserves the replacement body");
        } finally { owner.close(); stop(executor); }
        System.out.println("PASS actual-exit notification: capacity returned, owner lock released, synchronous replacement admitted exactly once");
    }

    private static void queuedExitNotification() throws Exception {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 1, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(2)) {
            @Override public void execute(Runnable action) {
                if (!getQueue().offer(action)) throw new RejectedExecutionException();
            }
        };
        ConcurrentLinkedQueue<Throwable> failures = new ConcurrentLinkedQueue<>();
        TaskOwner owner = new TaskOwner(executor, 1, failures::add);
        AtomicInteger bodies = new AtomicInteger(), exits = new AtomicInteger();
        try {
            Future<?> task = owner.submit(bodies::incrementAndGet, () -> {
                check(!Thread.holdsLock(owner) && owner.size() == 0, "queued cancel notifies after release outside lock");
                check(executor.getQueue().isEmpty(), "queued cancel removes executor entry before notification");
                exits.incrementAndGet();
            });
            Runnable dequeued = executor.getQueue().peek();
            check(dequeued != null && task.cancel(true), "queued task accepts cancellation");
            dequeued.run();
            owner.close(); owner.close(); task.cancel(true);
            check(task.isCancelled() && bodies.get() == 0 && exits.get() == 1 && failures.isEmpty(),
                    "queued cancellation and a late run notify once without executing work");
            refuses(() -> owner.submit(bodies::incrementAndGet, exits::incrementAndGet),
                    "closed owner still refuses new callback-bearing tasks");
            check(exits.get() == 1, "unadmitted closed-owner rejection has no exit callback");
        } finally { owner.close(); stop(executor); }
        System.out.println("PASS queued cancellation: one lock-free notification, no late body, no notification for unadmitted rejection");
    }

    private static void runningExitNotification() throws Exception {
        SharedTasks pool = new SharedTasks(1, 2, 2);
        ConcurrentLinkedQueue<Throwable> failures = new ConcurrentLinkedQueue<>();
        TaskOwner owner = pool.open("exit-owner", 1, failures::add);
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        CountDownLatch notified = new CountDownLatch(1);
        AtomicInteger exits = new AtomicInteger();
        AtomicReference<TaskOwner> reopened = new AtomicReference<>();
        try {
            Future<?> task = owner.submit(() -> { entered.countDown(); hold(release); }, () -> {
                try {
                    check(!Thread.holdsLock(owner) && owner.size() == 0, "cancelled running notification follows real release");
                    exits.incrementAndGet();
                    reopened.set(pool.open("exit-owner", 1, failures::add));
                } finally { notified.countDown(); }
            });
            await(entered, "callback-bearing non-cooperative task starts");
            owner.close(); task.cancel(true);
            check(task.isDone() && task.isCancelled() && owner.size() == 1 && exits.get() == 0,
                    "Future cancellation cannot publish actual exit or release running capacity");
            refuses(() -> pool.open("exit-owner", 1, failures::add), "old tail still blocks new owner");
            release.countDown(); await(notified, "cancelled worker eventually notifies actual exit");
            check(reopened.get() != null && exits.get() == 1 && failures.isEmpty(),
                    "notification can reopen the same feature only after old work leaves accounting");
            reopened.get().submit(() -> { }).get(5, TimeUnit.SECONDS);
            reopened.get().close(); owner.close();
            check(exits.get() == 1, "repeated close never repeats actual-exit notification");
        } finally {
            release.countDown(); pool.close();
            check(pool.awaitTermination(5, TimeUnit.SECONDS), "notification pool terminates");
        }
        System.out.println("PASS running cancellation: Future done precedes real exit, notification opens the next generation only after release");
    }

    private static void rejectedAndFailingExitNotifications() throws Exception {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 1, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(2));
        ConcurrentLinkedQueue<Throwable> failures = new ConcurrentLinkedQueue<>();
        TaskOwner owner = new TaskOwner(executor, 1, failures::add);
        AtomicInteger exits = new AtomicInteger();
        RuntimeException callbackFailure = new IllegalStateException("exit callback failure");
        try {
            owner.submit(() -> { }, () -> { throw callbackFailure; }).get(5, TimeUnit.SECONDS);
            executor.submit(() -> { }).get(5, TimeUnit.SECONDS);
            check(owner.size() == 0 && failures.size() == 1 && failures.peek() == callbackFailure,
                    "exit callback failure is reported after release without poisoning the worker");
            owner.submit(exits::incrementAndGet).get(5, TimeUnit.SECONDS);
            executor.submit(() -> { }).get(5, TimeUnit.SECONDS);
            check(exits.get() == 1, "worker still executes existing submit API after callback failure");
            executor.shutdown();
            refuses(() -> owner.submit(() -> { }, exits::incrementAndGet), "executor rejection remains explicit");
            check(owner.size() == 0 && exits.get() == 1, "executor refusal releases admission without notifying an unaccepted task");
        } finally { owner.close(); stop(executor); }
        System.out.println("PASS exit callback failure/reporting and executor rejection: no leaked capacity or false completion");
    }

    public static void main(String[] args) throws Exception {
        int rounds = args.length == 0 ? 100 : Integer.parseInt(args[0]);
        check(rounds > 0, "positive repetition count");
        closeHandoff(rounds);
        dequeuedBeforeRun();
        runningAndOtherOwner();
        completionBeforeRunExit();
        selfCloseAndRejection();
        exitNotificationAfterRelease();
        queuedExitNotification();
        runningExitNotification();
        rejectedAndFailingExitNotifications();
    }
}
