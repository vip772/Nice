package com.nice.mm.runtime.host.monet;

import android.app.Application;
import android.util.Log;
import android.view.View;
import java.io.File;

/** Explicit, time-limited local diagnostics for the 3180 Monet transition investigation. */
final class MonetTrace {
    private static final long SESSION_MS = 10 * 60_000L;
    private static final int LIMIT_PER_STREAM = 256;
    private static final String TAG = "NiceMonetTrace";
    static final int WINDOW = 0, BATCH = 1, APPLY = 2, NATIVE = 3, RESTORE = 4;
    private final long deadline;
    private final long session;
    private final int[] counts = new int[5];
    private int sequence;

    static MonetTrace open(Application application) {
        try {
            File marker = new File(application.getFilesDir(), "nice-monet-trace");
            long modified = marker.lastModified();
            long age = System.currentTimeMillis() - modified;
            return modified > 0 && age >= 0 && age < SESSION_MS
                    ? new MonetTrace(modified, SESSION_MS - age) : null;
        } catch (SecurityException unavailable) {
            return null;
        }
    }

    private MonetTrace(long session, long remaining) {
        this.session = session;
        this.deadline = System.nanoTime() + remaining * 1_000_000L;
        Log.i(TAG, "session=" + session + " event=begin");
    }

    boolean accepts(int stream) {
        return System.nanoTime() - deadline < 0 && counts[stream] <= LIMIT_PER_STREAM;
    }

    void record(int stream, String event, Object activity, View root, View target, int first, int second) {
        record(stream, event, activity, root, target, first, second, null);
    }

    void record(int stream, String event, Object activity, View root, View target, int first, int second, Object drawable) {
        if (!accepts(stream)) return;
        int count = counts[stream]++;
        if (count == LIMIT_PER_STREAM) {
            Log.i(TAG, "session=" + session + " seq=" + (++sequence) + " stream=" + stream + " event=limit");
            return;
        }
        Log.i(TAG, "session=" + session + " seq=" + (++sequence) + " ns=" + System.nanoTime()
                + " stream=" + stream + " event=" + event + " activity=" + identity(activity)
                + " page=" + type(activity) + " root=" + identity(root) + " view=" + identity(target)
                + " id=" + (target == null ? "-" : Integer.toHexString(target.getId()))
                + " drawable=" + type(drawable) + " drawableId=" + identity(drawable) + " first=" + Integer.toHexString(first) + " second=" + Integer.toHexString(second));
    }

    private static String identity(Object value) {
        return value == null ? "-" : Integer.toHexString(System.identityHashCode(value));
    }

    private static String type(Object value) {
        return value == null ? "-" : value.getClass().getName();
    }
}
