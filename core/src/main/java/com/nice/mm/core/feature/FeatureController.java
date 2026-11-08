package com.nice.mm.core.feature;

import com.nice.mm.core.lifecycle.ResourceScope;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** Lifecycle operations are serialized; invalidation precedes resource cleanup. */
public final class FeatureController implements AutoCloseable {
    public enum State { DISABLED, STARTING, ENABLED, STOPPING, FAILED }
    @FunctionalInterface public interface Installer { void install(Session session) throws Exception; }
    public static final class Session {
        private final ResourceScope resources;
        private final AtomicLong generation;
        private final long ticket;
        private Session(ResourceScope resources, AtomicLong generation, long ticket) {
            this.resources = resources; this.generation = generation; this.ticket = ticket;
        }
        public boolean isActive() { return generation.get() == ticket && !resources.isClosed(); }
        public void own(AutoCloseable handle) {
            if (!resources.own(handle)) throw new IllegalStateException("Resource ownership rejected");
        }
    }
    private final String id;
    private final int capacity;
    private final Consumer<Throwable> errors;
    private final AtomicLong generation = new AtomicLong();
    private volatile State state = State.DISABLED;
    private ResourceScope scope;
    private boolean transitioning;

    public FeatureController(String id, int capacity, Consumer<Throwable> errors) {
        if (!Objects.requireNonNull(id).matches("[a-z][a-z0-9_.]{0,79}") || capacity < 1)
            throw new IllegalArgumentException("Invalid feature metadata");
        this.id=id; this.capacity=capacity; this.errors=Objects.requireNonNull(errors);
    }
    public String id() { return id; }
    public State state() { return state; }
    public synchronized boolean enable(Installer installer) {
        Objects.requireNonNull(installer);
        if (transitioning) throw new IllegalStateException("Reentrant lifecycle transition");
        if (state == State.ENABLED) return true;
        transitioning=true; state=State.STARTING;
        ResourceScope next=new ResourceScope(capacity, this::report);
        scope=next;
        long ticket=generation.incrementAndGet();
        try {
            installer.install(new Session(next,generation,ticket));
            state=State.ENABLED;
            return true;
        } catch (Exception failure) {
            generation.incrementAndGet(); next.close(); scope=null; state=State.FAILED;
            report(failure);
            return false;
        } finally { transitioning=false; }
    }
    @Override public synchronized void close() {
        if (transitioning) throw new IllegalStateException("Reentrant lifecycle transition");
        transitioning=true;
        try {
            generation.incrementAndGet();
            state=State.STOPPING;
            if (scope!=null) scope.close();
            scope=null; state=State.DISABLED;
        } finally { transitioning=false; }
    }
    private void report(Throwable failure) {
        try { errors.accept(failure); } catch (RuntimeException ignored) { /* isolate reporting */ }
    }
}
