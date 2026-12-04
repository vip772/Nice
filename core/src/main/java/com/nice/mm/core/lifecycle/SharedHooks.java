package com.nice.mm.core.lifecycle;

import java.util.*;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/** Shared successful-call observation. Native installation/cleanup and dispatch never hold the registry lock. */
public final class SharedHooks<K, E> implements AutoCloseable {
    @FunctionalInterface public interface Installer<K, E> {
        AutoCloseable install(K key, Consumer<E> dispatch) throws Exception;
    }
    @SuppressWarnings("try")
    private final class Listener implements AutoCloseable {
        final Point point;
        final Consumer<E> callback;
        final AutoCloseable permit;
        volatile boolean active = true;
        boolean released;
        Listener(Point point, Consumer<E> callback, AutoCloseable permit) {
            this.point = point; this.callback = callback; this.permit = permit;
        }
        @Override public synchronized void close() throws Exception {
            if (released) return;
            boolean last;
            synchronized (SharedHooks.this) {
                if (active) {
                    active = false;
                    List<Listener> next = new ArrayList<>(point.listeners);
                    next.remove(this); point.listeners = List.copyOf(next);
                }
                last = point.listeners.isEmpty();
                if (last) { point.closing = true; point.retiring = this; }
            }
            if (last) {
                point.handle.close();
                synchronized (SharedHooks.this) { points.remove(point.key, point); }
            }
            permit.close(); released = true;
        }
    }
    private final class Point {
        final K key;
        volatile List<Listener> listeners = List.of();
        AutoCloseable handle;
        Listener retiring;
        boolean installing = true, closing;
        Point(K key) { this.key = key; }
        void dispatch(E event) {
            // One immutable snapshot preserves reentrant subscribe/close semantics without an iterator.
            List<Listener> snapshot = listeners;
            for (int index = 0, size = snapshot.size(); index < size; index++) {
                Listener listener = snapshot.get(index);
                if (!listener.active) continue;
                try { listener.callback.accept(event); }
                catch (Throwable failure) { report(failure); }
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
        this(points, new ResourceBudget(listeners, perFeature, features), installer, errors);
    }
    public SharedHooks(int points, Map<String, Long> partitions, Installer<K, E> installer, Consumer<Throwable> errors) {
        this(Math.max(1, points), new ResourceBudget(partitions), installer, errors);
    }
    private SharedHooks(int points, ResourceBudget subscriptions, Installer<K, E> installer, Consumer<Throwable> errors) {
        if (points < 1) throw new IllegalArgumentException();
        limit = points; this.subscriptions = subscriptions;
        this.installer = Objects.requireNonNull(installer); this.errors = Objects.requireNonNull(errors);
    }
    public AutoCloseable subscribe(K key, String feature, Consumer<E> callback) throws Exception {
        Objects.requireNonNull(key); Objects.requireNonNull(callback);
        Point point;
        AutoCloseable permit;
        synchronized (this) {
            if (closed) throw new RejectedExecutionException("Hooks closed");
            point = points.get(key);
            if (point != null && (point.installing || point.closing))
                throw new RejectedExecutionException("Hook transition pending");
            if (point == null && points.size() >= limit) throw new RejectedExecutionException("Hook points exceeded");
            permit = subscriptions.reserve(feature, 1);
            if (point == null) { point = new Point(key); points.put(key, point); }
            else {
                Listener listener = new Listener(point, callback, permit);
                List<Listener> next = new ArrayList<>(point.listeners); next.add(listener); point.listeners = List.copyOf(next);
                return listener;
            }
        }
        final Point created = point;
        try { created.handle = Objects.requireNonNull(installer.install(key, created::dispatch)); }
        catch (Exception | Error failure) {
            synchronized (this) { points.remove(key, created); }
            permit.close(); throw failure;
        }
        Listener listener = new Listener(created, callback, permit);
        boolean reject;
        synchronized (this) {
            created.installing = false;
            reject = closed;
            created.listeners = List.of(listener);
        }
        if (reject) {
            listener.close();
            throw new RejectedExecutionException("Hooks closed during installation");
        }
        return listener;
    }
    private void report(Throwable failure) {
        try { errors.accept(failure); } catch (Throwable ignored) { }
    }
    @Override public void close() {
        List<Listener> pending = new ArrayList<>();
        synchronized (this) {
            closed = true;
            for (Point point : points.values()) {
                pending.addAll(point.listeners);
                if (point.retiring != null) pending.add(point.retiring);
            }
        }
        for (Listener listener : pending) {
            try { listener.close(); } catch (Exception | Error failure) { report(failure); }
        }
    }
    public synchronized int pointCount() { return points.size(); }
    public long subscriptionCount() { return subscriptions.used(); }
}