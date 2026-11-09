package com.nice.mm.core.host;
import com.nice.mm.core.feature.FeatureContext;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
/** Bounded synchronous signal channel; events must be immutable value snapshots, never host receivers. */
public final class HostEvents<E> implements AutoCloseable {
    private static final class Slot<E> {
        volatile Consumer<E> callback;
        Slot(Consumer<E> callback) { this.callback = callback; }
    }
    private final CopyOnWriteArrayList<Slot<E>> subscribers = new CopyOnWriteArrayList<>();
    private final int capacity;
    private final Consumer<Throwable> errors;
    private boolean closed;
    public HostEvents(int capacity, Consumer<Throwable> errors) {
        if (capacity < 1 || capacity > 256) throw new IllegalArgumentException();
        this.capacity = capacity; this.errors = Objects.requireNonNull(errors);
    }
    public void subscribe(FeatureContext context, Consumer<E> callback) throws Exception {
        Objects.requireNonNull(callback);
        context.listen(() -> subscribe(context.guard(callback)));
    }
    /** Platform adapter entry. Feature code uses the FeatureContext overload. */
    public AutoCloseable subscribe(Consumer<E> callback) {
        Slot<E> slot = new Slot<>(Objects.requireNonNull(callback));
        synchronized (this) {
            if (closed || subscribers.size() >= capacity) throw new RejectedExecutionException("Event capacity");
            subscribers.add(slot);
        }
        return () -> { slot.callback = null; subscribers.remove(slot); };
    }
    /** No per-event task, retained history or queue; subscribers must return promptly. */
    public void publish(E event) {
        Objects.requireNonNull(event);
        for (Slot<E> slot : subscribers) {
            Consumer<E> callback = slot.callback;
            if (callback == null) continue;
            try { callback.accept(event); }
            catch (Throwable failure) {
                try { errors.accept(failure); } catch (Throwable ignored) { /* Isolate reporting. */ }
            }
        }
    }
    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        for (Slot<E> slot : subscribers) slot.callback = null;
        subscribers.clear();
    }
}
