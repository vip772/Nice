package com.nice.mm.core.lifecycle;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.Objects;

/** Shared executor is borrowed, never shut down. Completed tasks leave the owner; cancellation retains running work until exit. */
public final class TaskOwner implements AutoCloseable {
    private final ThreadPoolExecutor executor;
    private final int capacity;
    private final Consumer<Throwable> errors;
    private final Set<OwnedTask> tasks = new HashSet<>();
    private boolean closed;

    public TaskOwner(ThreadPoolExecutor executor, int capacity, Consumer<Throwable> errors) {
        if (capacity < 1 || executor.getQueue().remainingCapacity() == Integer.MAX_VALUE)
            throw new IllegalArgumentException("Bounded executor and positive capacity required");
        if (!(executor.getRejectedExecutionHandler() instanceof ThreadPoolExecutor.AbortPolicy))
            throw new IllegalArgumentException("Executor must reject explicitly");
        this.executor=executor; this.capacity=capacity; this.errors=Objects.requireNonNull(errors);
    }
    public Future<?> submit(Runnable work) {
        return submit(work, () -> { });
    }
    /** The completion callback runs only after an admitted task has left owner accounting. */
    public Future<?> submit(Runnable work, Runnable afterExit) {
        Objects.requireNonNull(work);
        Objects.requireNonNull(afterExit);
        OwnedTask task;
        RejectedExecutionException rejected = null;
        synchronized (this) {
            if (closed || tasks.size() >= capacity) throw new RejectedExecutionException("Owner unavailable");
            task = new OwnedTask(work, afterExit);
            tasks.add(task);
            try {
                executor.execute(task);
                // run() cannot pass its Owner lock until this admission is recorded.
                task.accepted = true;
            } catch (RejectedExecutionException failure) {
                tasks.remove(task);
                rejected = failure;
            }
        }
        if (rejected != null) {
            // FutureTask.done() is synchronous; never invoke it while holding the Owner lock.
            task.cancel(false);
            throw rejected;
        }
        return task;
    }
    private final class OwnedTask extends FutureTask<Void> {
        private final Runnable afterExit;
        private final java.util.concurrent.atomic.AtomicBoolean notified = new java.util.concurrent.atomic.AtomicBoolean();
        private boolean running;
        private boolean accepted;
        OwnedTask(Runnable work, Runnable afterExit) { super(work, null); this.afterExit = afterExit; }
        private void notifyExit() {
            if (!accepted || !notified.compareAndSet(false, true)) return;
            try { afterExit.run(); }
            catch (Throwable failure) { try { errors.accept(failure); } catch (Throwable ignored) { } }
        }
        @Override public void run() {
            boolean unavailable;
            synchronized (TaskOwner.this) {
                // close marks the owner before cancelling its snapshot outside this lock.
                // An interrupted worker can dequeue another task during that cancellation.
                unavailable = closed || isCancelled();
                if (!unavailable) running = true;
            }
            if (unavailable) {
                // Cancel outside the owner lock: done() can remove from the executor and
                // invoke another scheduling boundary. The body never acquired execution.
                cancel(false);
                return;
            }
            try { super.run(); }
            finally {
                synchronized (TaskOwner.this) { tasks.remove(this); }
                notifyExit();
            }
        }
        @Override protected void done() {
            final boolean unclaimed;
            synchronized (TaskOwner.this) {
                unclaimed = !running;
                if (unclaimed) tasks.remove(this);
            }
            try {
                executor.remove(this);
                if (!isCancelled()) {
                    try { get(); }
                    catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                    catch (ExecutionException failure) {
                        try { errors.accept(failure.getCause()); } catch (RuntimeException ignored) { }
                    }
                }
            } finally {
                // Running work signals from run() finally, after any error reporting tail.
                if (unclaimed) notifyExit();
            }
        }
    }
    /** Includes cancelled work until its run method has actually returned. */
    public synchronized int size() { return tasks.size(); }
    public synchronized boolean isClosed() { return closed; }
    @Override public void close() {
        FutureTask<?>[] pending;
        synchronized (this) {
            if (closed) return;
            closed = true;
            pending = tasks.toArray(new FutureTask<?>[0]);
        }
        for (FutureTask<?> task : pending) task.cancel(true);
    }
}
