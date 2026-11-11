package com.nice.mm.core.lifecycle;
import java.util.Objects;
/** Fixed recent-event window, not durable business deduplication. Expired slots are reusable.
 * Capacity saturation admits processing without retaining a new key, avoiding lost operations.
 */
public final class RecentEventWindow implements AutoCloseable {
    private final String[] keys;
    private final long[] times;
    private final long window;
    private boolean closed;
    public RecentEventWindow(int capacity, long windowNanos) {
        if (capacity < 1 || windowNanos < 1) throw new IllegalArgumentException("Invalid recent window");
        keys = new String[capacity]; times = new long[capacity]; window = windowNanos;
    }
    public synchronized boolean duplicate(String key, long now) {
        Objects.requireNonNull(key);
        if (closed) return true;
        int available = -1;
        for (int i = 0; i < keys.length; i++) {
            long elapsed = now - times[i];
            if (key.equals(keys[i])) {
                times[i] = now;
                return elapsed >= 0 && elapsed < window;
            }
            if (keys[i] == null || elapsed < 0 || elapsed >= window) available = i;
        }
        if (available >= 0) { keys[available] = key; times[available] = now; }
        return false;
    }
    @Override public synchronized void close() {
        closed = true;
        java.util.Arrays.fill(keys, null);
        java.util.Arrays.fill(times, 0);
    }
}