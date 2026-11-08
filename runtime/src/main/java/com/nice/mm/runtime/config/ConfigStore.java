package com.nice.mm.runtime.config;

import android.content.Context;
import android.net.Uri;
import android.util.AtomicFile;
import com.nice.mm.core.config.*;
import java.io.*;
import java.util.*;

/** Only this class touches the configuration file. Call from a worker, never a UI/Hook thread. */
public final class ConfigStore {
    public static final Uri URI=Uri.parse("content://com.nice.mm.config/settings");
    public static final ConfigSchema SCHEMA=ConfigSchema.standard();
    private static final Object LOCK=new Object();
    private final Context context;
    private final AtomicFile file;
    public ConfigStore(Context context) {
        this.context=context.getApplicationContext();
        file=new AtomicFile(new File(this.context.getFilesDir(),"nice-config-v1.bin"));
    }
    public Map<String,Object> read() throws IOException {
        synchronized (LOCK) {
            if (!file.getBaseFile().exists() && !new File(file.getBaseFile()+".bak").exists()) return SCHEMA.defaults();
            try (InputStream in=file.openRead()) {
                return ConfigCodec.decode(SCHEMA,ConfigCodec.readBounded(in),false);
            }
        }
    }
    public void update(String id, Object value) throws IOException {
        synchronized (LOCK) {
            Map<String,Object> values=new TreeMap<>(read()); values.put(id,value); write(values);
        }
    }
    private void write(Map<String,?> values) throws IOException {
        byte[] bytes=ConfigCodec.encode(SCHEMA,values,false);
        synchronized (LOCK) {
            FileOutputStream out=null;
            try {
                out=file.startWrite(); out.write(bytes); file.finishWrite(out);
            } catch (IOException | RuntimeException failure) {
                if (out!=null) file.failWrite(out);
                throw failure;
            }
        }
        try { context.getContentResolver().notifyChange(URI,null); }
        catch (RuntimeException ignored) { /* Persisted state remains valid; restart reads it. */ }
    }
    public void exportBackup(OutputStream out) throws IOException {
        out.write(ConfigCodec.encode(SCHEMA,read(),true));
    }
    public void restore(InputStream in) throws IOException {
        Map<String,Object> restored=ConfigCodec.decode(SCHEMA,ConfigCodec.readBounded(in),true);
        // Recovery never auto-enables host code from a file.
        Map<String,Object> safe=new TreeMap<>(restored);
        safe.put(ConfigSchema.MODULE.id(),false); safe.put(ConfigSchema.SAFE.id(),true);
        synchronized (LOCK) {
            Map<String,Object> merged=new TreeMap<>(read());
            for (SettingKey<?> key:SCHEMA.keys()) {
                if (key.backupPolicy()==BackupPolicy.INCLUDE) merged.put(key.id(),safe.get(key.id()));
            }
            write(merged);
        }
    }
    /** Explicit recovery works even if the old configuration is corrupt. */
    public void reset() throws IOException { write(SCHEMA.defaults()); }
}