package com.nice.mm.runtime.host.profile;

import android.content.Context;
import android.util.AtomicFile;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.HostEnvironment;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Private runtime observations, not user settings; account/group keys are SHA-256 filenames. */
public final class ProfileBindingFiles {
    private static final int MAX_GROUP_BYTES = 1024 * 1024;
    private static final int MAX_FILES = 128;
    private static final long MAX_TOTAL_BYTES = 32L * 1024 * 1024;
    enum Retention { KEEP_HISTORY, REPLACE_OLDEST }
    private final Retention retention;
    private final File directory;
    private final FeatureContext owner;

    public ProfileBindingFiles(Context context, FeatureContext owner) {
        this(context, owner, "profile-join-bindings");
    }

    ProfileBindingFiles(Context context, FeatureContext owner, String namespace) {
        this(context, owner, namespace, Retention.KEEP_HISTORY);
    }

    ProfileBindingFiles(Context context, FeatureContext owner, String namespace, Retention retention) {
        this.retention = retention;
        this.owner = owner;
        directory = new File(context.getNoBackupFilesDir(), "nice/" + namespace);
    }

    private File file(String key) {
        HostEnvironment.requireWorker();
        if (!owner.isActive())
            throw new java.util.concurrent.RejectedExecutionException(
                    "Profile binding generation closed");
        try {
            byte[] digest =
                    MessageDigest.getInstance("SHA-256")
                            .digest(key.getBytes(StandardCharsets.UTF_8));
            var name = new StringBuilder();
            for (byte value : digest)
                name.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
            return new File(directory, name + ".json");
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public boolean contains(String key) {
        return file(key).isFile();
    }

    public String read(String key) {
        File file = file(key);
        if (!file.isFile()) return null;
        if (file.length() > MAX_GROUP_BYTES)
            throw new IllegalStateException("Profile binding capacity");
        try {
            return new String(new AtomicFile(file).readFully(), StandardCharsets.UTF_8);
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Profile binding read failed", failure);
        }
    }

    public void write(String key, String value) {
        File file = file(key);
        byte[] data = value.getBytes(StandardCharsets.UTF_8);
        if (data.length > MAX_GROUP_BYTES)
            throw new IllegalStateException("Profile binding capacity");
        if (!directory.isDirectory() && !directory.mkdirs())
            throw new IllegalStateException("Profile binding directory unavailable");
        File[] existing = directory.listFiles();
        if (existing == null)
            throw new IllegalStateException("Profile binding directory unavailable");
        long used = 0;
        for (File saved : existing) used += saved.length();
        boolean newFile = !file.isFile();
        int resultingFiles = existing.length + (newFile ? 1 : 0);
        long resultingBytes = used - file.length() + data.length;
        if (retention == Retention.KEEP_HISTORY) {
            if (newFile && resultingFiles > MAX_FILES)
                throw new IllegalStateException("Profile binding group capacity");
            if (resultingBytes > MAX_TOTAL_BYTES)
                throw new IllegalStateException("Profile binding disk capacity");
        }
        AtomicFile atomic = new AtomicFile(file);
        FileOutputStream stream = null;
        try {
            stream = atomic.startWrite();
            stream.write(data);
            if (!owner.isActive()) {
                atomic.failWrite(stream);
                return;
            }
            // Stage successfully before evicting a reconstructible cache entry. History never evicts.
            if (retention == Retention.REPLACE_OLDEST)
                trimCache(existing, file, resultingFiles, resultingBytes);
            atomic.finishWrite(stream);
        } catch (java.io.IOException failure) {
            if (stream != null) atomic.failWrite(stream);
            throw new IllegalStateException("Profile binding write failed", failure);
        } catch (RuntimeException failure) {
            if (stream != null) atomic.failWrite(stream);
            throw failure;
        }
    }

    private void trimCache(File[] existing, File target, int count, long bytes) {
        while (count > MAX_FILES || bytes > MAX_TOTAL_BYTES) {
            // Usually one victim; read each timestamp once instead of filesystem calls in a sort.
            int oldest = -1;
            long oldestTime = Long.MAX_VALUE;
            for (int i = 0; i < existing.length; i++) {
                File saved = existing[i];
                if (saved == null || saved.equals(target) || !isCacheFile(saved)) continue;
                long time = saved.lastModified();
                if (oldest < 0 || time < oldestTime || (time == oldestTime
                        && saved.getName().compareTo(existing[oldest].getName()) < 0)) {
                    oldest = i;
                    oldestTime = time;
                }
            }
            if (oldest < 0) throw new IllegalStateException("Profile cache capacity");
            if (!owner.isActive())
                throw new java.util.concurrent.RejectedExecutionException(
                        "Profile binding generation closed");
            File saved = existing[oldest];
            long size = saved.length();
            if (!saved.delete()) throw new IllegalStateException("Profile cache eviction failed");
            existing[oldest] = null;
            count--;
            bytes -= size;
        }
    }

    private static boolean isCacheFile(File file) {
        String name = file.getName();
        if (name.length() != 69 || !name.endsWith(".json") || !file.isFile()) return false;
        for (int i = 0; i < 64; i++) {
            char value = name.charAt(i);
            if (!(value >= '0' && value <= '9') && !(value >= 'a' && value <= 'f')) return false;
        }
        return true;
    }
}
