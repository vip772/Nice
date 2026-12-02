package com.nice.mm.runtime.host;

import android.content.Context;
import android.os.ParcelFileDescriptor;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Opens an already-local favorite image/video without loading the favorite entity or downloading. */
public final class HostGroupLeaveFavoriteMedia implements DeferredCleanup {
    public static final long MAX_MEDIA_BYTES = 256L * 1024 * 1024;
    private static final int COPY_BUFFER_BYTES = 8 * 1024;
    private static final int MAX_FIELD_CHARS = 4096;
    private static final String CACHE_DIRECTORY = "group_leave_favorite_media";

    /** Bounded scalar projection of rq0 wire fields T/I/d/K/M; contains no host objects. */
    public record MediaData(String dataId, int nativeType, String data, String extension, String owner) { }

    @FunctionalInterface interface TemporaryFileDeleter { boolean delete(File file); }

    private final Context application;
    private final Constructor<?> protoConstructor;
    private final Field protoDataId, protoType, protoData, protoExtension, protoOwner;
    private final Method favoritePath, vfsRead, vfsExists;
    private final TemporaryFileDeleter temporaryFileDeleter;
    private final Object cleanupLock = new Object();
    private File pendingTemporary;
    private boolean closed, inFlight;

    public HostGroupLeaveFavoriteMedia(Context context, ClassLoader loader) throws Exception {
        this(context, loader, File::delete);
    }

    HostGroupLeaveFavoriteMedia(Context context, ClassLoader loader, TemporaryFileDeleter temporaryFileDeleter) throws Exception {
        Objects.requireNonNull(context);
        Objects.requireNonNull(loader);
        this.temporaryFileDeleter = Objects.requireNonNull(temporaryFileDeleter);
        Context app = context.getApplicationContext();
        application = app == null ? context : app;

        Class<?> proto = Class.forName("pc5.rq0", false, loader);
        protoConstructor = proto.getDeclaredConstructor();
        protoConstructor.setAccessible(true);
        protoDataId = proto.getField("T");
        protoType = proto.getField("I");
        protoData = proto.getField("d");
        protoExtension = proto.getField("K");
        protoOwner = proto.getField("M");
        if (protoDataId.getType() != String.class || protoType.getType() != int.class
                || protoData.getType() != String.class || protoExtension.getType() != String.class
                || protoOwner.getType() != String.class) {
            throw new NoSuchFieldException("Favorite media proto scalar signature");
        }

        Class<?> favorite = Class.forName("tc2.s2", false, loader);
        favoritePath = favorite.getDeclaredMethod("y", proto);
        favoritePath.setAccessible(true);
        if (!Modifier.isStatic(favoritePath.getModifiers()) || favoritePath.getReturnType() != String.class) {
            throw new NoSuchMethodException("Favorite media path signature");
        }

        Class<?> vfs = Class.forName("com.tencent.mm.vfs.z6", false, loader);
        vfsRead = vfs.getDeclaredMethod("E", String.class);
        vfsExists = vfs.getDeclaredMethod("j", String.class);
        if (!Modifier.isStatic(vfsRead.getModifiers()) || vfsRead.getReturnType() != InputStream.class
                || !Modifier.isStatic(vfsExists.getModifiers()) || vfsExists.getReturnType() != boolean.class) {
            throw new NoSuchMethodException("Favorite media VFS signature");
        }
        vfsRead.setAccessible(true);
        vfsExists.setAccessible(true);
    }

    /**
     * Must run on the caller's existing worker. The caller validates the selected localId/type and
     * account/database generation from its bounded row before supplying these five proto scalars.
     * The returned descriptor is owned and must be closed by the caller.
     */
    public ParcelFileDescriptor open(MediaData data, int favoriteType, BooleanSupplier current) throws IOException {
        HostEnvironment.requireWorker();
        if (!beginOpen()) return null;
        try {
            if ((favoriteType != 2 && favoriteType != 4) || data == null || current == null || !isCurrent(current)) return null;
            validate(data);

            Object proto = newProto(data);
            if (!isCurrent(current)) return null;
            String path = invokePath(proto);
            if (path == null || path.isEmpty() || !isCurrent(current)) return null;

            File regular = new File(path);
            if (regular.isFile()) {
                long length = regular.length();
                if (length <= 0 || length > MAX_MEDIA_BYTES || !isCurrent(current)) return null;
                ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(regular, ParcelFileDescriptor.MODE_READ_ONLY);
                if (isCurrent(current)) return descriptor;
                descriptor.close();
                return null;
            }
            if (!vfsAvailable(path) || !isCurrent(current)) return null;
            return copyVfsToDescriptor(path, current);
        } finally {
            finishOpen();
        }
    }

    @Override public void close() {
        synchronized (cleanupLock) {
            closed = true;
            if (!inFlight) deletePendingLocked();
        }
    }

    @Override public boolean cleanupComplete() {
        synchronized (cleanupLock) {
            if (pendingTemporary != null) {
                try { if (!pendingTemporary.exists()) pendingTemporary = null; }
                catch (SecurityException ignored) { return false; }
            }
            return closed && !inFlight && pendingTemporary == null;
        }
    }

    private boolean beginOpen() {
        synchronized (cleanupLock) {
            if (closed || inFlight || !deletePendingLocked()) return false;
            inFlight = true;
            return true;
        }
    }

    private void finishOpen() {
        synchronized (cleanupLock) {
            inFlight = false;
            if (closed) deletePendingLocked();
        }
    }

    private void registerTemporary(File file) throws IOException {
        synchronized (cleanupLock) {
            if (pendingTemporary != null) throw new IOException("Favorite media cleanup debt is still pending");
            pendingTemporary = file;
        }
    }

    private boolean deleteTemporary(File file) {
        synchronized (cleanupLock) {
            try {
                if (pendingTemporary == file) return deletePendingLocked();
                return !file.exists();
            } catch (SecurityException ignored) {
                return false;
            }
        }
    }

    private boolean deletePendingLocked() {
        File file = pendingTemporary;
        if (file == null) return true;
        try {
            if (!file.exists() || temporaryFileDeleter.delete(file) || !file.exists()) {
                pendingTemporary = null;
                return true;
            }
        } catch (SecurityException ignored) {
            // Keep the path as an owned cleanup debt for close/next-open retry.
        }
        return false;
    }

    private static void validate(MediaData data) throws IOException {
        if (data.dataId() == null || data.dataId().isEmpty() || !bounded(data.dataId())
                || !bounded(data.data()) || !bounded(data.extension()) || !bounded(data.owner())) {
            throw new IOException("Favorite media metadata is invalid");
        }
    }

    private static boolean bounded(String value) {
        return value == null || value.length() <= MAX_FIELD_CHARS && value.indexOf('\0') < 0;
    }

    private Object newProto(MediaData data) throws IOException {
        try {
            Object proto = protoConstructor.newInstance();
            protoDataId.set(proto, data.dataId());
            protoType.setInt(proto, data.nativeType());
            protoData.set(proto, data.data());
            protoExtension.set(proto, data.extension());
            protoOwner.set(proto, data.owner());
            return proto;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            throw new IOException("Favorite media metadata could not be prepared", failure);
        }
    }

    private String invokePath(Object proto) throws IOException {
        try {
            Object path = HostReflection.invoke(favoritePath, null, proto);
            return path instanceof String value ? value : null;
        } catch (Exception failure) {
            throw new IOException("Favorite media path lookup failed", failure);
        }
    }

    private boolean vfsAvailable(String path) throws IOException {
        try {
            return Boolean.TRUE.equals(HostReflection.invoke(vfsExists, null, path));
        } catch (Exception failure) {
            throw new IOException("Favorite media VFS check failed", failure);
        }
    }

    private ParcelFileDescriptor copyVfsToDescriptor(String path, BooleanSupplier current) throws IOException {
        File directory = new File(application.getCacheDir(), CACHE_DIRECTORY);
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
            throw new IOException("Favorite media cache is unavailable");
        }
        File temporary = File.createTempFile("favorite-", ".media", directory);
        registerTemporary(temporary);
        ParcelFileDescriptor descriptor = null;
        boolean transferred = false;
        Throwable failure = null;
        try {
            if (!isCurrent(current)) return null;
            long total = 0;
            try (InputStream input = openVfs(path); FileOutputStream output = new FileOutputStream(temporary)) {
                byte[] buffer = new byte[COPY_BUFFER_BYTES];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (!isCurrent(current)) return null;
                    total = checkedTotal(total, count);
                    output.write(buffer, 0, count);
                }
            }
            if (total <= 0 || !isCurrent(current)) return null;
            descriptor = ParcelFileDescriptor.open(temporary, ParcelFileDescriptor.MODE_READ_ONLY);
            if (!deleteTemporary(temporary)) throw new IOException("Favorite media temporary unlink failed; cleanup retained");
            if (!isCurrent(current)) return null;
            transferred = true;
            return descriptor;
        } catch (IOException | RuntimeException | Error problem) {
            failure = problem;
            throw problem;
        } finally {
            IOException cleanupFailure = null;
            if (!transferred && descriptor != null) {
                try { descriptor.close(); }
                catch (IOException closeFailure) { cleanupFailure = closeFailure; }
            }
            if (!transferred && !deleteTemporary(temporary)) {
                IOException unlinkFailure = new IOException("Favorite media temporary cleanup debt remains");
                if (cleanupFailure == null) cleanupFailure = unlinkFailure;
                else cleanupFailure.addSuppressed(unlinkFailure);
            }
            if (cleanupFailure != null) {
                if (failure != null) failure.addSuppressed(cleanupFailure);
                else throw cleanupFailure;
            }
        }
    }

    private InputStream openVfs(String path) throws IOException {
        try {
            Object input = HostReflection.invoke(vfsRead, null, path);
            if (input instanceof InputStream stream) return stream;
            throw new IOException("Favorite media VFS stream unavailable");
        } catch (IOException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IOException("Favorite media VFS open failed", failure);
        }
    }

    private static long checkedTotal(long total, int count) throws IOException {
        if (count < 0 || total < 0 || total > MAX_MEDIA_BYTES - count) {
            throw new IOException("Favorite media exceeds the 256 MiB limit");
        }
        return total + count;
    }

    private boolean isCurrent(BooleanSupplier current) {
        synchronized (cleanupLock) {
            if (closed) return false;
        }
        return !Thread.currentThread().isInterrupted() && current.getAsBoolean();
    }
}
