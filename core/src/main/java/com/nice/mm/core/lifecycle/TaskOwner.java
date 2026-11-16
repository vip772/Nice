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
    public synchronized Future<?> submit(Runnable work) {
        Objects.requireNonNull(work);
        if (closed || tasks.size() >= capacity) throw new RejectedExecutionException("Owner unavailable");
        OwnedTask task = new OwnedTask(work);
        tasks.add(task);
        try { executor.execute(task); }
        catch (RejectedExecutionException rejected) { task.cancel(false); throw rejected; }
        return task;
    }
    private final class OwnedTask extends FutureTask<Void> {
        private boolean running;
        OwnedTask(Runnable work) { super(work, null); }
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
            }
        }
        @Override protected void done() {
            synchronized (TaskOwner.this) {
                if (!running) tasks.remove(this);
            }
            executor.remove(this);
            if (!isCancelled()) {
                try { get(); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                catch (ExecutionException failure) {
                    try { errors.accept(failure.getCause()); } catch (RuntimeException ignored) { }
                }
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
