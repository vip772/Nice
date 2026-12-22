package com.nice.mm.runtime.license;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.concurrent.RejectedExecutionException;

/** One wake-up per host process. Hook callbacks only read the monotonic deadline. */
public final class OfflineLicenseExpiry implements AutoCloseable {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable wake;
    private volatile long deadline;
    private boolean closed;

    public OfflineLicenseExpiry(Runnable refresh) {
        // A callback already dequeued before renewal must never revoke the new grant.
        wake = () -> { if (expired()) refresh.run(); };
    }

    public boolean active() { return deadline > SystemClock.elapsedRealtime(); }

    /** Handler delays exclude deep sleep. On resume, also check elapsed time directly. */
    public boolean expired() {
        long current = deadline;
        return current != 0 && current <= SystemClock.elapsedRealtime();
    }

    public synchronized void arm(long next) {
        if (closed) return;
        handler.removeCallbacks(wake);
        deadline = next;
        long delay = next - SystemClock.elapsedRealtime();
        if (delay > 0 && !handler.postDelayed(wake, delay)) {
            deadline = 0;
            throw new RejectedExecutionException("License expiry unavailable");
        }
    }

    /** Recalculate the Handler delay after a partial sleep. False asks the control worker to reverify. */
    public synchronized boolean rearmAfterResume() {
        if (closed || deadline == 0) return true;
        try { arm(deadline); }
        catch (RejectedExecutionException rejected) { return false; }
        return active();
    }

    public synchronized void clear() {
        deadline = 0;
        handler.removeCallbacks(wake);
    }

    @Override public synchronized void close() {
        closed = true;
        clear();
    }
}
