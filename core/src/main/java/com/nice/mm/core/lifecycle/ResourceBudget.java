package com.nice.mm.core.lifecycle;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

/** Weighted reservations. Rejection never evicts resources belonging to another feature. */
public final class ResourceBudget {
    private final long totalLimit, ownerLimit;
    private final int ownerCount;
    private final Map<String, Long> owners = new HashMap<>();
    private final Map<String, Long> partitions;
    private long used;
    public ResourceBudget(long totalLimit, long ownerLimit, int ownerCount) {
        if (totalLimit < 1 || ownerLimit < 1 || ownerLimit > totalLimit || ownerCount < 1)
            throw new IllegalArgumentException();
        this.totalLimit = totalLimit; this.ownerLimit = ownerLimit; this.ownerCount = ownerCount;
        this.partitions = null;
    }
    /** Each declared owner has reserved capacity; total equals the sum, so owners cannot crowd each other out. */
    public ResourceBudget(Map<String, Long> partitions) {
        this.partitions = Map.copyOf(partitions);
        long total = 0, maximum = 0;
        for (var entry : this.partitions.entrySet()) {
            if (entry.getKey().isBlank() || entry.getValue() < 0) throw new IllegalArgumentException("Invalid partition");
            total = Math.addExact(total, entry.getValue());
            maximum = Math.max(maximum, entry.getValue());
        }
        this.totalLimit = total; this.ownerLimit = maximum; this.ownerCount = partitions.size();
    }
    public synchronized AutoCloseable reserve(String owner, long weight) {
        java.util.Objects.requireNonNull(owner);
        long previous = owners.getOrDefault(owner, 0L);
        if (weight < 1) throw new IllegalArgumentException();
        long limit = partitions == null ? ownerLimit : partitions.getOrDefault(owner, 0L);
        if (weight > totalLimit - used || weight > limit - previous ||
                previous == 0 && owners.size() >= ownerCount)
            throw new RejectedExecutionException("Resource budget exceeded");
        used += weight; owners.put(owner, previous + weight);
        return new AutoCloseable() {
            private boolean closed;
            @Override public void close() {
                synchronized (ResourceBudget.this) {
                    if (closed) return;
                    closed = true; used -= weight;
                    long remaining = owners.get(owner) - weight;
                    if (remaining == 0) owners.remove(owner); else owners.put(owner, remaining);
                }
            }
        };
    }
    public synchronized long used() { return used; }
    public synchronized long used(String owner) { return owners.getOrDefault(owner, 0L); }
}