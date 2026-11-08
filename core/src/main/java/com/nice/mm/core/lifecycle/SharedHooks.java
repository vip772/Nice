package com.nice.mm.core.lifecycle;

import java.util.*;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/** Shared observation only. Mutations are serialized; dispatch does not acquire the registry lock. */
public final class SharedHooks<K, E> implements AutoCloseable {
    @FunctionalInterface public interface Installer<K, E> {
        AutoCloseable install(K key, Consumer<E> dispatch) throws Exception;
    }
    @SuppressWarnings("try")
    private final class Listener implements AutoCloseable {
        private final Point point;
        private final Consumer<E> callback;
        private final AutoCloseable permit;
        private volatile boolean active = true;
        Listener(Point point, Consumer<E> callback, AutoCloseable permit) {
            this.point = point; this.callback = callback; this.permit = permit;
        }
        @Override public void close() throws Exception {
            synchronized (SharedHooks.this) {
                if (!active) return;
                active = false;
                List<Listener> next = new ArrayList<>(point.listeners);
                next.remove(this); point.listeners = List.copyOf(next);
                permit.close();
                if (next.isEmpty()) release(point);
            }
        }
    }
    private final class Point {
        private final K key;
        private volatile List<Listener> listeners = List.of();
        private AutoCloseable handle;
        private boolean poisoned;
        Point(K key) { this.key = key; }
        void dispatch(E event) {
            for (Listener listener : listeners) {
                if (!listener.active) continue;
                try { listener.callback.accept(event); }
                catch (Exception failure) { report(failure); }
            }
        }
    }
    private final Map<K, Point> points = new LinkedHashMap<>();
    private final int limit;
    private final ResourceBudget subscriptions;
    private final Installer<K, E> installer;
    private final Consumer<Throwable> errors;
    private boolean closed;
    public SharedHooks(int points, int listeners, int perFeature, int features,
                       Installer<K, E> installer, Consumer<Throwable> errors) {
        if (points < 1) throw new IllegalArgumentException();
        limit = points; subscriptions = new ResourceBudget(listeners, perFeature, features);
        this.installer = Objects.requireNonNull(installer); this.errors = Objects.requireNonNull(errors);
    }
    public synchronized AutoCloseable subscribe(K key, String feature, Consumer<E> callback) throws Exception {
        Objects.requireNonNull(key); Objects.requireNonNull(callback);
        if (closed) throw new RejectedExecutionException("Hooks closed");
        Point point = points.get(key);
        if (point != null && point.poisoned) throw new RejectedExecutionException("Unhook failed");
        if (point == null && points.size() >= limit) throw new RejectedExecutionException("Hook points exceeded");
        AutoCloseable permit = subscriptions.reserve(feature, 1);
        if (point == null) {
            point = new Point(key);
            try { point.handle = Objects.requireNonNull(installer.install(key, point::dispatch)); }
            catch (Exception failure) { permit.close(); throw failure; }
            points.put(key, point);
        }
        Listener listener = new Listener(point, callback, permit);
        List<Listener> next = new ArrayList<>(point.listeners); next.add(listener);
        point.listeners = List.copyOf(next);
        return listener;
    }
    private void release(Point point) throws Exception {
        try { point.handle.close(); points.remove(point.key); }
        catch (Exception failure) { point.poisoned = true; throw failure; }
    }
    private void report(Throwable failure) {
        try { errors.accept(failure); } catch (RuntimeException ignored) { }
    }
    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        for (Point point : new ArrayList<>(points.values())) {
            for (Listener listener : point.listeners) {
                try { listener.close(); } catch (Exception failure) { report(failure); }
            }
        }
    }
    public synchronized int pointCount() { return points.size(); }
    public long subscriptionCount() { return subscriptions.used(); }
}