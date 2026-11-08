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
    private boolean closed;

    public ResourceScope(int capacity, Consumer<Throwable> reportFailure) {
        if (capacity < 1) throw new IllegalArgumentException("capacity must be positive");
        this.capacity = capacity;
        this.reportFailure = Objects.requireNonNull(reportFailure);
    }

    /** A rejected handle is closed immediately; false signals installation must roll back. */
    public boolean own(AutoCloseable resource) {
        Objects.requireNonNull(resource);
        synchronized (this) {
            if (!closed && resources.size() < capacity) {
                resources.addFirst(resource);
                return true;
            }
        }
        release(resource);
        return false;
    }

    public synchronized boolean isClosed() { return closed; }
    public synchronized int size() { return resources.size(); }

    @Override public void close() {
        Deque<AutoCloseable> pending;
        synchronized (this) {
            if (closed) return;
            closed = true;
            pending = new ArrayDeque<>(resources);
            resources.clear();
        }
        for (AutoCloseable resource : pending) release(resource);
    }

    private void release(AutoCloseable resource) {
        try {
            resource.close();
        } catch (Exception failure) {
            try { reportFailure.accept(failure); }
            catch (RuntimeException ignored) { /* Reporting cannot interrupt cleanup. */ }
        }
    }
}
