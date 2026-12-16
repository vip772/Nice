package com.nice.mm.core.lifecycle;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** FIFO control mailbox with a reserved terminal operation and no caller execution. */
public final class ControlScheduler implements AutoCloseable {
    private static final ThreadLocal<Boolean> CONTROL = new ThreadLocal<>();
    /** Cleanup adapters may run bounded filesystem release only inside this existing control worker. */
    public static boolean isControlThread() { return Boolean.TRUE.equals(CONTROL.get()); }
    private record Command(String key, Runnable work) { }
    private final ArrayDeque<Command> pending = new ArrayDeque<>();
    private final Set<String> keys = new HashSet<>();
    private final ThreadPoolExecutor executor;
    private final int capacity;
    private final Runnable cleanup;
    private final Consumer<Throwable> errors;
    private int ordinary;
    private boolean draining;
    private boolean closed;
    public ControlScheduler(int capacity, Runnable cleanup, Consumer<Throwable> errors) {
        if (capacity < 1) throw new IllegalArgumentException("Positive capacity required");
        this.capacity = capacity;
        this.cleanup = Objects.requireNonNull(cleanup);
        this.errors = Objects.requireNonNull(errors);
        executor = new ThreadPoolExecutor(1, 1, 15, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(1), work -> {
                    Thread thread = new Thread(work, "Nice-control");
                    thread.setDaemon(true); return thread;
                }, new ThreadPoolExecutor.AbortPolicy());
        executor.allowCoreThreadTimeOut(true);
    }
    /** Pending keys coalesce at their FIFO position; running work permits one successor. */
    public synchronized void submit(String key, Runnable work) {
        Objects.requireNonNull(work);
        if (closed) throw new RejectedExecutionException("Control closed");
        if (key != null && keys.contains(key)) return;
        if (key == null && ordinary >= capacity || key != null && keys.size() >= 2)
            throw new RejectedExecutionException("Control budget exceeded");
        pending.addLast(new Command(key, work));
        if (key != null) keys.add(key); else ordinary++;
        try { schedule(); }
        catch (RuntimeException failure) {
            pending.removeLast(); if (key != null) keys.remove(key); else ordinary--; throw failure;
        }
    }
    private void schedule() {
        if (!draining) {
            draining = true;
            try { executor.execute(this::drain); }
            catch (RuntimeException failure) { draining = false; throw failure; }
        }
    }
    private void drain() {
        for (;;) {
            Command command;
            synchronized (this) {
                command = pending.pollFirst();
                if (command != null) {
                    if (command.key() != null) keys.remove(command.key()); else ordinary--;
                }
                if (command == null && !closed) { draining = false; return; }
            }
            if (command == null) {
                try { runIsolated(cleanup); }
                finally { executor.shutdown(); }
                return;
            }
            runIsolated(command.work());
        }
    }
    private void runIsolated(Runnable work) {
        CONTROL.set(Boolean.TRUE);
        try { work.run(); }
        catch (VirtualMachineError | ThreadDeath fatal) { throw fatal; }
        catch (Throwable failure) {
            try { errors.accept(failure); }
            catch (VirtualMachineError | ThreadDeath fatal) { throw fatal; }
            catch (Throwable ignored) { /* A broken diagnostic consumer cannot strand cleanup. */ }
        } finally { CONTROL.remove(); }
    }
    /** No wait, retry thread or queue slot is needed for close. Accepted commands run before cleanup. */
    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        schedule();
    }
    public synchronized int pendingCount() { return pending.size(); }
    public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
        return executor.awaitTermination(timeout, unit);
    }
}
