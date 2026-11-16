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
        TaskOwner owner = new TaskOwner(executor, 1, error -> {
            observed.set(error); reporting.countDown(); hold(release);
        });
        try {
            Future<?> task = owner.submit(() -> { throw failure; });
            await(reporting, "exception completion enters reporting");
            try { task.get(5, TimeUnit.SECONDS); throw new AssertionError("task failure missing"); }
            catch (ExecutionException expected) { check(expected.getCause() == failure, "future retains original error"); }
            owner.close();
            check(task.isDone() && !task.isCancelled() && owner.size() == 1 && observed.get() == failure,
                    "completed future cannot free still-running error-report cleanup");
            release.countDown(); executor.submit(() -> { }).get(5, TimeUnit.SECONDS);
            check(owner.size() == 0, "finally releases task only after reporting returns");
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

    public static void main(String[] args) throws Exception {
        int rounds = args.length == 0 ? 100 : Integer.parseInt(args[0]);
        check(rounds > 0, "positive repetition count");
        closeHandoff(rounds);
        dequeuedBeforeRun();
        runningAndOtherOwner();
        completionBeforeRunExit();
        selfCloseAndRejection();
    }
}
