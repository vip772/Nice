package com.nice.mm.core.host;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.RejectedExecutionException;
/** Lazy bounded domains. Installation and cleanup never run under the registry lock. */
@SuppressWarnings("try")
public final class HostCapabilities implements AutoCloseable {
    @FunctionalInterface public interface Factory<T> { T open() throws Exception; }
    public enum State { ABSENT, IDLE, STARTING, READY, CLOSING, FAILED, CLOSED }
    private static final class Entry {
        final Factory<? extends AutoCloseable> factory;
        State state = State.IDLE;
        AutoCloseable value;
        int users;
        boolean orphaned;
        boolean releasing;
        Entry(Factory<? extends AutoCloseable> factory) { this.factory = factory; }
    }
    private final Map<CapabilityKey<?>, Entry> entries = new HashMap<>();
    private final int capacity;
    private final int maxLeases;
    private int leases;
    private boolean closed;
    public HostCapabilities(int capacity, int maxLeases) {
        if (capacity < 1 || maxLeases < 1) throw new IllegalArgumentException();
        this.capacity = capacity; this.maxLeases = maxLeases;
    }
    public synchronized <T extends AutoCloseable> void register(CapabilityKey<T> key, Factory<T> factory) {
        Objects.requireNonNull(key); Objects.requireNonNull(factory);
        if (closed || entries.size() >= capacity || entries.containsKey(key) ||
                entries.keySet().stream().anyMatch(existing -> existing.id().equals(key.id())))
            throw new RejectedExecutionException("Capability registration unavailable");
        entries.put(key, new Entry(factory));
    }
    /** A new loader must not share any ready, opening or still-draining service. */
    public synchronized boolean idle() {
        return !closed && leases == 0 && entries.values().stream().allMatch(entry -> entry.state == State.IDLE);
    }
    public synchronized State state(CapabilityKey<?> key) {
        if (closed) return State.CLOSED;
        Entry entry = entries.get(key); return entry == null ? State.ABSENT : entry.state;
    }
    public <T extends AutoCloseable> CapabilityLease<T> acquire(CapabilityKey<T> key) throws Exception {
        Entry entry;
        boolean open;
        synchronized (this) {
            entry = entries.get(key);
            if (closed || entry == null || leases >= maxLeases ||
                    (entry.state != State.IDLE && entry.state != State.READY))
                throw new RejectedExecutionException("Capability unavailable");
            open = entry.state == State.IDLE;
            if (open) entry.state = State.STARTING;
            entry.users++; leases++;
        }
        if (open) {
            AutoCloseable value;
            try { value = key.type().cast(Objects.requireNonNull(entry.factory.open())); }
            catch (Throwable failure) {
                synchronized (this) { entry.state = State.FAILED; entry.users--; leases--; }
                if (failure instanceof Exception exception) throw exception;
                throw (Error) failure;
            }
            boolean rejected;
            synchronized (this) {
                entry.value = value; rejected = closed;
                entry.state = rejected ? State.CLOSING : State.READY;
                if (rejected) entry.orphaned = true;
            }
            if (rejected) {
                release(entry);
                throw new RejectedExecutionException("Capability runtime closed");
            }
        }
        class Lease implements CapabilityLease<T>, DeferredCleanup {
            private boolean released;
            public T get() {
                synchronized (HostCapabilities.this) {
                    if (released || closed || entry.state != State.READY)
                        throw new RejectedExecutionException("Capability lease closed");
                    return key.type().cast(entry.value);
                }
            }
            public synchronized void close() throws Exception {
                boolean last;
                synchronized (HostCapabilities.this) {
                    if (released) return;
                    last = entry.users == 1;
                    if (last) entry.state = State.CLOSING;
                    else { released = true; entry.users--; leases--; }
                }
                // Pending or failed final cleanup keeps this lease charged for an explicit retry.
                if (last) {
                    AutoCloseable value;
                    synchronized (HostCapabilities.this) { value = entry.value; }
                    try {
                        if (value != null) value.close();
                        if (value instanceof DeferredCleanup deferred && !deferred.cleanupComplete()) return;
                    } catch (Exception | Error failure) {
                        synchronized (HostCapabilities.this) { entry.state = State.FAILED; }
                        throw failure;
                    }
                    synchronized (HostCapabilities.this) {
                        entry.value = null; released = true; entry.users--; leases--;
                        entry.state = closed ? State.CLOSED : State.IDLE;
                    }
                }
            }
            public synchronized boolean cleanupComplete() { return released; }
        }
        return new Lease();
    }
    private void release(Entry entry) throws Exception {
        AutoCloseable value;
        synchronized (this) {
            if (entry.releasing || entry.value == null) return;
            entry.releasing = true;
            value = entry.value;
        }
        try {
            value.close();
            if (value instanceof DeferredCleanup deferred && !deferred.cleanupComplete()) return;
            synchronized (this) {
                entry.value = null;
                if (entry.orphaned) { entry.orphaned = false; entry.users--; leases--; }
                entry.state = closed ? State.CLOSED : State.IDLE;
            }
        } catch (Exception | Error failure) {
            synchronized (this) { entry.state = State.FAILED; }
            throw failure;
        } finally {
            synchronized (this) { entry.releasing = false; }
        }
    }
    /** Leases drain before service cleanup; active consumers are not destroyed underneath. */
    @Override public void close() {
        var pending = new java.util.ArrayList<Entry>();
        synchronized (this) {
            closed = true;
            for (Entry entry : entries.values()) {
                if (entry.orphaned && !entry.releasing &&
                        (entry.state == State.FAILED || entry.state == State.CLOSING)) {
                    entry.state = State.CLOSING;
                    pending.add(entry);
                } else if (entry.users == 0 && entry.state == State.IDLE) entry.state = State.CLOSED;
            }
        }
        Throwable failure = null;
        for (Entry entry : pending) {
            try { release(entry); }
            catch (Exception | Error cleanup) {
                if (failure == null) failure = cleanup;
                else if (failure != cleanup) failure.addSuppressed(cleanup);
            }
        }
        if (failure instanceof RuntimeException runtime) throw runtime;
        if (failure instanceof Error error) throw error;
        if (failure != null) throw new IllegalStateException("Capability cleanup failed", failure);
    }
}
