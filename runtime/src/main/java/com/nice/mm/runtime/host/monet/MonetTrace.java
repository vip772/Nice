package com.nice.mm.runtime.host.monet;

import android.app.Application;
import android.os.Process;
import android.util.Log;
import android.view.View;
import java.io.File;

/** Explicit, time-limited local diagnostics for the 3180 Monet transition investigation. */
final class MonetTrace {
    private static final long SESSION_MS = 30 * 60_000L;
    private static final int LIMIT_PER_EVENT = 4096;
    private static final int TOTAL_LIMIT = 64 * (LIMIT_PER_EVENT + 1);
    private static final int SURFACE_LIMIT = 8208;
    private static final int SURFACE_EVENT_LIMIT = 512;
    private static final int SURFACE_SLOT_START = 48;
    private static final String TAG = "NiceMonetTrace";
    static final int WINDOW = 0, BATCH = 1, APPLY = 2, NATIVE = 3, RESTORE = 4, SURFACE = 5;
    private final long deadline;
    private final long session;
    private final int processId;
    private final String[] events = new String[64];
    private final int[] streams = new int[64];
    private final int[] counts = new int[64];
    private final long[] keys = new long[1024];
    private final long[] values = new long[1024];
    private final long[] times = new long[1024];
    private int total;
    private int surfaceTotal;
    private boolean totalReported;
    private boolean surfaceSlotsReported;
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
        this.processId = Process.myPid();
        this.deadline = System.nanoTime() + remaining * 1_000_000L;
        Log.i(TAG, "session=" + session + " pid=" + processId + " event=begin");
    }

    boolean accepts(int stream) {
        return System.nanoTime() - deadline < 0
                && (stream == SURFACE ? surfaceTotal < SURFACE_LIMIT : total <= TOTAL_LIMIT);
    }

    void record(int stream, String event, Object activity, View root, View target, int first, int second) {
        record(stream, event, activity, root, target, first, second, null);
    }

    void record(int stream, String event, Object activity, View root, View target, int first, int second, Object drawable) {
        if (!accepts(stream)) return;
        if (stream != SURFACE && total == TOTAL_LIMIT) {
            if (!totalReported) {
                totalReported = true;
                Log.i(TAG, "session=" + session + " pid=" + processId + " event=total_limit");
            }
            return;
        }
        int slot = -1;
        int slotStart = stream == SURFACE ? SURFACE_SLOT_START : 0;
        int slotEnd = stream == SURFACE ? events.length : SURFACE_SLOT_START;
        for (int i = slotStart; i < slotEnd; i++) {
            if (events[i] == null) { events[i] = event; streams[i] = stream; slot = i; break; }
            if (streams[i] == stream && events[i].equals(event)) { slot = i; break; }
        }
        if (slot < 0) {
            if (stream == SURFACE) {
                if (!surfaceSlotsReported) {
                    surfaceSlotsReported = true;
                    Log.i(TAG, "session=" + session + " pid=" + processId + " event=surface_event_slots_limit");
                }
                surfaceTotal = SURFACE_LIMIT;
            } else {
                Log.i(TAG, "session=" + session + " pid=" + processId + " event=event_slots_limit");
                total = TOTAL_LIMIT;
            }
            return;
        }
        int eventLimit = stream == SURFACE ? SURFACE_EVENT_LIMIT : LIMIT_PER_EVENT;
        if (counts[slot] > eventLimit) return;
        // Primitive identities only; never retain pages or Drawables.
        long key = ((long) System.identityHashCode(target) << 32)
                ^ System.identityHashCode(root) ^ ((long) slot << 17)
                ^ ((long) System.identityHashCode(activity) << 1);
        long value = ((long) first << 32) ^ (second & 0xffffffffL)
                ^ ((long) System.identityHashCode(drawable) * 0x9e3779b9L);
        int sample = (int) (key ^ (key >>> 32)) & (keys.length - 1);
        long now = System.nanoTime();
        if (times[sample] != 0 && keys[sample] == key && values[sample] == value
                && now - times[sample] < 5_000_000_000L) return;
        keys[sample] = key; values[sample] = value; times[sample] = now;
        if (stream == SURFACE) surfaceTotal++;
        else total++;
        if (counts[slot]++ == eventLimit) {
            Log.i(TAG, "session=" + session + " pid=" + processId + " seq=" + (++sequence) + " stream=" + stream
                    + " event=limit source=" + event);
            return;
        }
        Log.i(TAG, "session=" + session + " pid=" + processId + " seq=" + (++sequence) + " ns=" + System.nanoTime()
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
