package com.nice.mm.core.feature;

import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.ResourceScope;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** Lifecycle operations are serialized; invalidation precedes resource cleanup. */
public final class FeatureController implements AutoCloseable {
    public enum State { DISABLED, STARTING, WAITING, ENABLED, STOPPING, FAILED }
    @FunctionalInterface public interface Installer { void install(Session session) throws Exception; }
    public static final class Session {
        private final ResourceScope resources;
        private final AtomicLong generation;
        private final long ticket;
        private final Runnable invalidated;
        private Runnable refreshTurn;
        private final boolean turn;
        private Session(ResourceScope resources, AtomicLong generation, long ticket, Runnable invalidated, boolean turn) {
            this.turn = turn;
            this.resources = resources; this.generation = generation; this.ticket = ticket;
            this.invalidated = invalidated;
        }
        public boolean isActive() { return generation.get() == ticket && !resources.isClosed(); }
        /** Installation failure invalidates callbacks before best-effort resource rollback. */
        boolean abortInstallation() {
            if (turn) {
                if (!isActive()) return false;
                resources.close();
                invalidated.run();
                return true;
            }
            boolean changed = generation.compareAndSet(ticket, ticket + 1);
            if (changed) invalidated.run();
            resources.close();
            return changed;
        }
        // A single replaceable child keeps the command subscription in its parent generation.
        // Both share the parent ticket. Retiring a turn closes only its own acquisition scope.
        void installTurns(int limit, Installer installer, Consumer<Throwable> errors) throws Exception {
            if (turn || refreshTurn != null) throw new IllegalStateException("Turn owner already installed");
            final class Turns implements DeferredCleanup {
                private volatile ResourceScope current;
                void open() throws Exception {
                    if (!isActive() || current != null && !current.isClosed()) return;
                    if (current != null) {
                        current.close();
                        if (current.size() != 0) { invalidated.run(); return; }
                    }
                    current = new ResourceScope(limit, errors, true);
                    if (!isActive()) { current.close(); return; }
                    Session next = new Session(current, generation, ticket, invalidated, true);
                    try { installer.install(next); }
                    catch (Exception | Error failure) { current.close(); throw failure; }
                }
                @Override public void close() { if (current != null) current.close(); }
                @Override public boolean cleanupComplete() { return current == null || current.isClosed() && current.size() == 0; }
            }
            Turns turns = new Turns();
            own(turns);
            turns.open();
            refreshTurn = () -> {
                try { turns.open(); }
                catch (Exception | LinkageError failure) { invalidated.run(); errors.accept(failure); }
            };
        }
        public <T extends AutoCloseable> T acquire(ResourceScope.Acquisition<T> acquisition) throws Exception {
            return resources.acquire(acquisition);
        }
        public AutoCloseable lease(ResourceScope.Acquisition<? extends AutoCloseable> acquisition) throws Exception { return resources.lease(acquisition); }
        public void own(AutoCloseable handle) {
            if (!resources.own(handle)) throw new IllegalStateException("Resource ownership rejected");
        }
    }
    private final String id;
    private final int capacity;
    private final Consumer<Throwable> errors;
    private final Runnable invalidated;
    private final AtomicLong generation = new AtomicLong();
    private volatile State state = State.DISABLED;
    private volatile Session activeSession;
    private ResourceScope scope;
    private boolean transitioning;

    public FeatureController(String id, int capacity, Consumer<Throwable> errors) {
        this(id, capacity, errors, () -> { });
    }
    FeatureController(String id, int capacity, Consumer<Throwable> errors, Runnable invalidated) {
        if (!Objects.requireNonNull(id).matches("[a-z][a-z0-9_.]{0,79}") || capacity < 1)
            throw new IllegalArgumentException("Invalid feature metadata");
        this.id=id; this.capacity=capacity; this.errors=Objects.requireNonNull(errors);
        this.invalidated=Objects.requireNonNull(invalidated);
    }
    public String id() { return id; }
    public State state() {
        State current = state;
        Session session = activeSession;
        return current == State.ENABLED && (session == null || !session.isActive()) ? State.FAILED : current;
    }
    public synchronized boolean enable(Installer installer) {
        Objects.requireNonNull(installer);
        if (transitioning) throw new IllegalStateException("Reentrant lifecycle transition");
        if (state() == State.ENABLED) {
            Runnable refresh = activeSession.refreshTurn;
            if (refresh != null) {
                transitioning = true;
                try { refresh.run(); }
                finally { transitioning = false; }
            }
            return true;
        }
        if (scope != null) {
            scope.close();
            if (scope.size() != 0) { state = State.FAILED; return false; }
            scope = null;
        }
        transitioning=true; state=State.STARTING;
        ResourceScope next=new ResourceScope(capacity, this::report, true);
        scope=next;
        long ticket=generation.incrementAndGet();
        try {
            Session session = new Session(next, generation, ticket, invalidated, false);
            activeSession = session;
            installer.install(session);
            if (!session.isActive()) throw new IllegalStateException("Feature installation aborted");
            state=State.ENABLED;
            return true;
        } catch (Throwable failure) {
            generation.incrementAndGet();
            next.close();
            scope = next.size() == 0 ? null : next;
            activeSession = null;
            // Only the exact readiness signal, with fully released resources, may wait quietly.
            // A cleanup failure still reports FAILED and keeps its ownership for explicit retry.
            boolean waiting = failure instanceof com.nice.mm.core.host.HostNotReadyException && scope == null;
            state = waiting ? State.WAITING : State.FAILED;
            if (!waiting) report(failure);
            return false;
        } finally { transitioning=false; }
    }
    /** A prerequisite is waiting for the host. Release this generation without running its installer. */
    synchronized void awaitHost() {
        if (state == State.WAITING) return;
        close();
        if (state == State.DISABLED) state = State.WAITING;
    }
    @Override public synchronized void close() {
        if (transitioning) throw new IllegalStateException("Reentrant lifecycle transition");
        transitioning=true;
        try {
            generation.incrementAndGet();
            activeSession=null;
            state=State.STOPPING;
            if (scope!=null) scope.close();
            if (scope != null && scope.size() != 0) state=State.FAILED;
            else { scope=null; state=State.DISABLED; }
        } finally { transitioning=false; }
    }
    private void report(Throwable failure) {
        try { errors.accept(failure); } catch (Throwable ignored) { /* isolate reporting */ }
    }
}
