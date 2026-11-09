package com.nice.mm.core.host;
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
                if (rejected) { entry.users--; leases--; }
            }
            if (rejected) {
                release(entry);
                throw new RejectedExecutionException("Capability runtime closed");
            }
        }
        return new CapabilityLease<>() {
            private boolean released;
            public T get() {
                synchronized (HostCapabilities.this) {
                    if (released || closed || entry.state != State.READY)
                        throw new RejectedExecutionException("Capability lease closed");
                    return key.type().cast(entry.value);
                }
            }
            public void close() throws Exception {
                boolean last;
                synchronized (HostCapabilities.this) {
                    if (released) return;
                    released = true; entry.users--; leases--;
                    last = entry.users == 0;
                    if (last) entry.state = State.CLOSING;
                }
                if (last) release(entry);
            }
        };
    }
    private void release(Entry entry) throws Exception {
        AutoCloseable value;
        synchronized (this) { value = entry.value; }
        try { if (value != null) value.close(); }
        catch (Exception | Error failure) { synchronized (this) { entry.state = State.FAILED; } throw failure; }
        synchronized (this) { entry.value = null; entry.state = closed ? State.CLOSED : State.IDLE; }
    }
    /** Leases drain before service cleanup; active consumers are not destroyed underneath. */
    @Override public synchronized void close() {
        closed = true;
        for (Entry entry : entries.values()) {
            if (entry.users == 0 && entry.state == State.IDLE) entry.state = State.CLOSED;
        }
    }
}
