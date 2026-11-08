package com.nice.mm.core.lifecycle;

/** Constant-space admission gate. Uses monotonic time and never delays a host callback. */
public final class ErrorBudget {
    private final long interval;
    private boolean admitted;
    private long last;

    public ErrorBudget(long interval) {
        if (interval <= 0) throw new IllegalArgumentException("Positive interval required");
        this.interval = interval;
    }

    public synchronized boolean acquire(long now) {
        if (admitted && now - last < interval) return false;
        admitted = true;
        last = now;
        return true;
    }
}
