package com.nice.mm.core.lifecycle;

import java.util.*;

/** Explicitly weighted cache; limits reject inserts and never evict another owner's data. */
public final class BudgetCache<K, V> implements AutoCloseable {
    private record Entry<V>(V value, AutoCloseable permit, AutoCloseable slot) { }
    private final Map<K, Entry<V>> entries = new HashMap<>();
    private final ResourceBudget budget, slots;
    private final String owner;
    private final int capacity;
    private boolean closed;
    public BudgetCache(ResourceBudget budget, String owner, int capacity) {
        this(budget, null, owner, capacity);
    }
    public BudgetCache(ResourceBudget budget, ResourceBudget slots, String owner, int capacity) {
        if (capacity < 0 || capacity == 0 && slots == null) throw new IllegalArgumentException();
        this.slots = slots;
        this.budget = Objects.requireNonNull(budget); this.owner = Objects.requireNonNull(owner);
        this.capacity = capacity;
    }
    /** Caller supplies retained byte weight including referenced payload; no implicit decoding here. */
    public synchronized void put(K key, V value, long weight) throws Exception {
        Objects.requireNonNull(key); Objects.requireNonNull(value);
        if (closed || entries.containsKey(key) || entries.size() >= capacity)
            throw new java.util.concurrent.RejectedExecutionException("Cache unavailable or duplicate key");
        AutoCloseable slot = slots == null ? () -> { } : slots.reserve(owner, 1);
        try {
            AutoCloseable permit = budget.reserve(owner, weight);
            entries.put(key, new Entry<>(value, permit, slot));
        } catch (Exception | Error failure) { slot.close(); throw failure; }
    }
    public synchronized V get(K key) {
        Entry<V> entry = entries.get(key); return entry == null ? null : entry.value();
    }
    public synchronized void remove(K key) throws Exception {
        Entry<V> entry = entries.remove(key); if (entry != null) { entry.permit().close(); entry.slot().close(); }
    }
    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        for (Entry<V> entry : entries.values()) {
            try { entry.permit().close(); entry.slot().close(); } catch (Exception impossible) { throw new IllegalStateException(impossible); }
        }
        entries.clear();
    }
    public synchronized void removeIf(java.util.function.BiPredicate<K, V> predicate) throws Exception {
        java.util.Iterator<Map.Entry<K, Entry<V>>> iterator = entries.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<K, Entry<V>> item = iterator.next();
            if (predicate.test(item.getKey(), item.getValue().value())) {
                item.getValue().permit().close(); item.getValue().slot().close();
                iterator.remove();
            }
        }
    }
    public synchronized int size() { return entries.size(); }
}