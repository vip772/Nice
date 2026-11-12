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
    private final File directory;
    private final FeatureContext owner;

    public ProfileBindingFiles(Context context, FeatureContext owner) {
        this(context, owner, "profile-join-bindings");
    }

    ProfileBindingFiles(Context context, FeatureContext owner, String namespace) {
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
        String[] files = directory.list();
        if (!file.isFile() && (files == null || files.length >= MAX_FILES))
            throw new IllegalStateException("Profile binding group capacity");
        File[] existing = directory.listFiles();
        long used = 0;
        if (existing == null)
            throw new IllegalStateException("Profile binding directory unavailable");
        for (File saved : existing) used += saved.length();
        if (used - file.length() + data.length > MAX_TOTAL_BYTES)
            throw new IllegalStateException("Profile binding disk capacity");
        AtomicFile atomic = new AtomicFile(file);
        FileOutputStream stream = null;
        try {
            stream = atomic.startWrite();
            stream.write(data);
            if (!owner.isActive()) {
                atomic.failWrite(stream);
                return;
            }
            atomic.finishWrite(stream);
        } catch (java.io.IOException failure) {
            if (stream != null) atomic.failWrite(stream);
            throw new IllegalStateException("Profile binding write failed", failure);
        }
    }
}
