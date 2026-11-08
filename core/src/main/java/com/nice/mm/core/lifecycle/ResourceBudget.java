package com.nice.mm.core.lifecycle;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

/** Weighted reservations. Rejection never evicts resources belonging to another feature. */
public final class ResourceBudget {
    private final long totalLimit, ownerLimit;
    private final int ownerCount;
    private final Map<String, Long> owners = new HashMap<>();
    private long used;
    public ResourceBudget(long totalLimit, long ownerLimit, int ownerCount) {
        if (totalLimit < 1 || ownerLimit < 1 || ownerLimit > totalLimit || ownerCount < 1)
            throw new IllegalArgumentException();
        this.totalLimit = totalLimit; this.ownerLimit = ownerLimit; this.ownerCount = ownerCount;
    }
    public synchronized AutoCloseable reserve(String owner, long weight) {
        java.util.Objects.requireNonNull(owner);
        long previous = owners.getOrDefault(owner, 0L);
        if (weight < 1) throw new IllegalArgumentException();
        if (weight > totalLimit - used || weight > ownerLimit - previous ||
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
}