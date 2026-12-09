package com.nice.mm.runtime.config;

import android.content.Context;
import android.os.SystemClock;
import android.util.AtomicFile;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

/** Temporary, one-use authorization for the next main WeChat process. Not a configuration key. */
final class ColdStartTicket {
    private static final String NAME = "nice-cold-start-once";
    private static final long ARM_WINDOW_NANOS = TimeUnit.MINUTES.toNanos(5);
    private static final long ARM_WINDOW_MILLIS = TimeUnit.MINUTES.toMillis(5);

    private ColdStartTicket() { }

    static synchronized void arm(Context context) throws IOException {
        AtomicFile file = new AtomicFile(new File(context.getFilesDir(), NAME));
        FileOutputStream stream = file.startWrite();
        try {
            var output = new DataOutputStream(stream);
            output.writeLong(SystemClock.elapsedRealtimeNanos());
            output.writeLong(System.currentTimeMillis());
            output.flush();
            file.finishWrite(stream);
        } catch (IOException | RuntimeException failure) {
            file.failWrite(stream);
            throw failure;
        }
    }

    static synchronized boolean claim(Context context, long startedElapsed) {
        if (startedElapsed <= 0L) return false;
        try {
            File path = new File(context.getFilesDir(), NAME);
            // Unarmed requests do not open a file or change the configuration snapshot.
            if (!path.isFile() && !new File(path + ".bak").isFile()) return false;
            AtomicFile file = new AtomicFile(path);
            long elapsed = SystemClock.elapsedRealtimeNanos(), wall = System.currentTimeMillis();
            long armed, armedWall;
            try (var input = new DataInputStream(file.openRead())) {
                armed = input.readLong();
                armedWall = input.readLong();
                if (input.read() != -1) return false;
            }
            if (armed <= 0 || armed > elapsed || elapsed - armed > ARM_WINDOW_NANOS
                    || armedWall <= 0 || armedWall > wall || wall - armedWall > ARM_WINDOW_MILLIS) {
                file.delete();
                return false;
            }
            if (startedElapsed <= armed || startedElapsed > elapsed) return false;
            file.delete();
            return !path.exists() && !new File(path + ".bak").exists();
        } catch (IOException | RuntimeException unavailable) {
            return false; // Probe failure must never reject an otherwise valid configuration snapshot.
        }
    }
}
