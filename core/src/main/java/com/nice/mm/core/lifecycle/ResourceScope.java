package com.nice.mm.core.lifecycle;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.function.Consumer;

/** Bounded handle owner, not a task scheduler. Register each handle once. */
public final class ResourceScope implements AutoCloseable {
    private final Deque<AutoCloseable> resources = new ArrayDeque<>();
    private final Consumer<Throwable> reportFailure;
    private final int capacity;
    private final boolean retryFailures;
    // One-way generation flag. The resource deque and in-flight accounting stay under the scope lock.
    private volatile boolean closed;
    private boolean releasing;
    private int inFlight;

    public ResourceScope(int capacity, Consumer<Throwable> reportFailure) {
        this(capacity, reportFailure, false);
    }
    /** Retry mode is reserved for bounded feature generations whose failed handles stay charged. */
    public ResourceScope(int capacity, Consumer<Throwable> reportFailure, boolean retryFailures) {
        this.retryFailures = retryFailures;
        if (capacity < 1) throw new IllegalArgumentException("capacity must be positive");
        this.capacity = capacity;
        this.reportFailure = Objects.requireNonNull(reportFailure);
    }

    /** A rejected handle is closed immediately; false signals installation must roll back. */
    public boolean own(AutoCloseable resource) {
        Objects.requireNonNull(resource);
        synchronized (this) {
            if (!closed && resources.size() + inFlight < capacity) {
                resources.addFirst(resource);
                return true;
            }
        }
        synchronized (this) { inFlight++; }
        boolean complete = release(resource);
        synchronized (this) {
            if (!complete && (retryFailures || resource instanceof Slot)) resources.addFirst(resource);
            inFlight--;
        }
        return false;
    }

    @FunctionalInterface public interface Acquisition<T extends AutoCloseable> {
        T acquire() throws Exception;
    }
    /** Reserve cleanup ownership before invoking external acquisition. */
    public <T extends AutoCloseable> T acquire(Acquisition<T> acquisition) throws Exception {
        Objects.requireNonNull(acquisition);
        Slot slot = new Slot();
        synchronized (this) {
            if (closed || resources.size() + inFlight >= capacity)
                throw new java.util.concurrent.RejectedExecutionException("Resource ownership capacity exceeded");
            resources.addFirst(slot);
        }
        T handle;
        try { handle = Objects.requireNonNull(acquisition.acquire()); }
        catch (Exception | Error failure) {
            synchronized (slot) { slot.ready = true; }
            synchronized (this) { resources.remove(slot); }
            throw failure;
        }
        synchronized (slot) { slot.handle = handle; slot.ready = true; }
        if (isClosed()) {
            // Keep the reserved slot if rollback fails or is asynchronous.
            if (release(slot)) synchronized (this) { resources.remove(slot); }
            throw new java.util.concurrent.RejectedExecutionException("Resource generation closed during acquisition");
        }
        return handle;
    }
    /** Reusable ownership for dynamic subscriptions. Completed leases leave the generation ledger. */
    @SuppressWarnings("try")
    public AutoCloseable lease(Acquisition<? extends AutoCloseable> acquisition) throws Exception {
        final class Lease implements DeferredCleanup {
            AutoCloseable handle;
            boolean complete;
            public synchronized void close() throws Exception {
                if (complete) return;
                handle.close();
                if (handle instanceof DeferredCleanup deferred && !deferred.cleanupComplete()) return;
                complete = true;
                handle = null;
                synchronized (ResourceScope.this) {
                    resources.removeIf(item -> item instanceof Slot slot && slot.handle == this);
                }
            }
            public synchronized boolean cleanupComplete() { return complete; }
        }
        return acquire(() -> { Lease lease = new Lease(); lease.handle = acquisition.acquire(); return lease; });
    }
    @SuppressWarnings("try")
    private static final class Slot implements DeferredCleanup {
        private volatile AutoCloseable handle;
        private boolean ready;
        private boolean complete;
        private boolean busy;
        @Override public void close() throws Exception {
            AutoCloseable current;
            synchronized (this) {
                if (!ready || complete || busy) return;
                busy = true;
                current = handle;
            }
            boolean done = false;
            try {
                if (current != null) current.close();
                done = !(current instanceof DeferredCleanup deferred) || deferred.cleanupComplete();
            } finally {
                synchronized (this) {
                    if (done) { complete = true; handle = null; }
                    busy = false;
                }
            }
        }
        @Override public synchronized boolean cleanupComplete() { return complete; }
    }

    public boolean isClosed() { return closed; }
    public synchronized int size() { return resources.size() + inFlight; }

    @Override public void close() {
        Deque<AutoCloseable> pending;
        synchronized (this) {
            if (releasing || (closed && !retryFailures && resources.isEmpty())) return;
            closed = true;
            releasing = true;
            pending = new ArrayDeque<>(resources);
            resources.clear();
            inFlight += pending.size();
        }
        try {
            for (AutoCloseable resource : pending) {
                boolean complete = release(resource);
                synchronized (this) {
                    if (!complete && (retryFailures || resource instanceof Slot)) resources.addLast(resource);
                    inFlight--;
                }
            }
        } finally { synchronized (this) { releasing = false; } }
    }

    private boolean release(AutoCloseable resource) {
        try {
            resource.close();
            return !(resource instanceof DeferredCleanup deferred) || deferred.cleanupComplete();
        } catch (Throwable failure) {
            try { reportFailure.accept(failure); }
            catch (Throwable ignored) { /* Reporting cannot interrupt cleanup. */ }
            return false;
        }
    }
}
