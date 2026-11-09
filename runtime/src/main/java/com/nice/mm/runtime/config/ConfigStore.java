package com.nice.mm.runtime.config;

import android.content.Context;
import android.net.Uri;
import android.util.AtomicFile;
import com.nice.mm.core.config.*;
import java.io.*;
import java.util.*;

/** Sole configuration disk owner. Call from a worker, never a UI or hook callback. */
public final class ConfigStore {
    public static final Uri URI = Uri.parse("content://com.nice.mm.config/settings");
    public static final ConfigSchema SCHEMA = ConfigSchema.standard();
    private static final Object LOCK = new Object();
    private final Context context;
    private final AtomicFile file;
    private final AtomicFile legacy;

    public ConfigStore(Context context) {
        this.context = context.getApplicationContext();
        file = new AtomicFile(new File(this.context.getFilesDir(), "nice-config-v2.bin"));
        legacy = new AtomicFile(new File(this.context.getFilesDir(), "nice-config-v1.bin"));
    }
    private static boolean exists(AtomicFile file) {
        return file.getBaseFile().exists() || new File(file.getBaseFile() + ".bak").exists();
    }
    public Map<String,Object> read() throws IOException {
        synchronized (LOCK) {
            if (!exists(file)) {
                if (exists(legacy)) {
                    try (InputStream input = legacy.openRead()) {
                        ConfigCodec.decode(ConfigSchema.legacy(), ConfigCodec.readBounded(input), false);
                    }
                    write(SCHEMA.defaults());
                    legacy.delete();
                }
                return SCHEMA.defaults();
            }
            try (InputStream input = file.openRead()) {
                return ConfigCodec.decode(SCHEMA, ConfigCodec.readBounded(input), false);
            }
        }
    }
    /** Serialize the logging decision with setting updates; reports after disable cannot append events. */
    public void report(android.os.Bundle report) throws IOException {
        synchronized (LOCK) {
            boolean enabled = Boolean.TRUE.equals(read().get(ConfigSchema.LOGGING_ENABLED.id()));
            new RuntimeDiagnostics(context).report(report, enabled);
        }
    }
    public void update(String id, Object value) throws IOException {
        updateAll(Map.of(id, value));
    }
    /** One atomic commit and one notification for coalesced setting changes. */
    public void updateAll(Map<String, ?> updates) throws IOException {
        synchronized (LOCK) {
            Map<String,Object> values = new TreeMap<>(read());
            values.putAll(updates);
            write(values);
        }
    }
    private void write(Map<String,?> values) throws IOException {
        byte[] bytes = ConfigCodec.encode(SCHEMA, values, false);
        synchronized (LOCK) {
            FileOutputStream output = null;
            try {
                output = file.startWrite(); output.write(bytes); file.finishWrite(output);
            } catch (IOException | RuntimeException failure) {
                if (output != null) file.failWrite(output);
                throw failure;
            }
        }
        try { context.getContentResolver().notifyChange(URI, null); }
        catch (RuntimeException ignored) { /* Committed data remains valid. */ }
    }
    public void exportBackup(OutputStream output) throws IOException {
        output.write(ConfigCodec.encode(SCHEMA, read(), true));
    }
    public void restore(InputStream input) throws IOException {
        write(ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.readBounded(input), true));
    }
    public void reset() throws IOException {
        write(SCHEMA.defaults());
        synchronized (LOCK) { legacy.delete(); }
    }
}
