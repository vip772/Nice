package com.nice.mm.runtime.config;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Looper;
import com.nice.mm.core.feature.CustomFriendAvatarSettings;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.Map;

/** Worker-only import of the source's sampled, centre-cropped square PNG avatars. */
public final class CustomAvatarMedia {
    private static final byte[] PNG_SIGNATURE = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
    private CustomAvatarMedia() { }

    public static String importDocument(Context context, Uri uri) throws IOException {
        requireWorker();
        File raw = File.createTempFile("nice-avatar-source-", ".tmp", context.getCacheDir());
        File normalized = null;
        Bitmap source = null;
        Bitmap square = null;
        Throwable failure = null;
        try {
            try (InputStream input = context.getContentResolver().openInputStream(uri);
                    FileOutputStream output = new FileOutputStream(raw)) {
                if (input == null) throw new IOException("Avatar document unavailable");
                byte[] block = new byte[8192];
                long total = 0;
                int count;
                while ((count = input.read(block)) != -1) {
                    ensureActive();
                    total += count;
                    if (total > CustomFriendAvatarSettings.MAX_RAW_BYTES) throw new IOException("Avatar input capacity");
                    output.write(block, 0, count);
                }
                if (total == 0) throw new IOException("Empty avatar document");
            }
            BitmapFactory.Options bounds = bounds(raw);
            int sample = 1;
            while (bounds.outWidth / sample > CustomFriendAvatarSettings.MAX_DIMENSION
                    || bounds.outHeight / sample > CustomFriendAvatarSettings.MAX_DIMENSION) {
                sample *= 2;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            ensureActive();
            source = BitmapFactory.decodeFile(raw.getAbsolutePath(), options);
            if (source == null || source.isRecycled() || source.getWidth() <= 0 || source.getHeight() <= 0)
                throw new IOException("Invalid avatar image");
            int edge = Math.min(source.getWidth(), source.getHeight());
            if (edge > CustomFriendAvatarSettings.MAX_DIMENSION) throw new IOException("Avatar pixel capacity");
            square = source.getWidth() == edge && source.getHeight() == edge ? source
                    : Bitmap.createBitmap(source, (source.getWidth() - edge) / 2,
                            (source.getHeight() - edge) / 2, edge, edge);
            normalized = File.createTempFile("nice-avatar-", ".png", context.getCacheDir());
            try (FileOutputStream file = new FileOutputStream(normalized);
                    OutputStream output = new BoundedOutput(file, CustomFriendAvatarSettings.MAX_FILE_BYTES)) {
                if (!square.compress(Bitmap.CompressFormat.PNG, 100, output)) throw new IOException("Avatar encoding failed");
                output.flush();
                file.getFD().sync();
            }
            ensureActive();
            validate(normalized);
            String id = digest(normalized) + ".png";
            ensureActive();
            new PaymentMediaStore(context).publish(id, normalized);
            return PaymentMediaStore.PREFIX + id;
        } catch (IOException | RuntimeException | Error error) {
            failure = error;
            throw error;
        } finally {
            Throwable cleanup = cleanup(raw, normalized, source, square);
            if (cleanup != null) {
                if (failure != null) failure.addSuppressed(cleanup);
                else if (cleanup instanceof IOException error) throw error;
                else if (cleanup instanceof RuntimeException error) throw error;
                else throw (Error) cleanup;
            }
        }
    }

    /** Restore rejects foreign, corrupt, oversized and non-normalized files before publication. */
    public static void validate(File file) throws IOException {
        requireWorker();
        ensureActive();
        if (!file.isFile() || file.length() <= 0 || file.length() > CustomFriendAvatarSettings.MAX_FILE_BYTES)
            throw new IOException("Avatar attachment capacity");
        try (InputStream input = new FileInputStream(file)) {
            for (byte expected : PNG_SIGNATURE) if (input.read() != (expected & 255))
                throw new IOException("Avatar PNG required");
        }
        BitmapFactory.Options bounds = bounds(file);
        if (!"image/png".equals(bounds.outMimeType) || bounds.outWidth != bounds.outHeight
                || bounds.outWidth > CustomFriendAvatarSettings.MAX_DIMENSION)
            throw new IOException("Avatar square PNG capacity");
        Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath());
        if (bitmap == null) throw new IOException("Invalid avatar PNG");
        try {
            if (bitmap.isRecycled() || bitmap.getWidth() != bounds.outWidth || bitmap.getHeight() != bounds.outHeight
                    || bitmap.getAllocationByteCount() > 4L * CustomFriendAvatarSettings.MAX_DIMENSION
                            * CustomFriendAvatarSettings.MAX_DIMENSION)
                throw new IOException("Avatar decoded capacity");
        } finally { if (!bitmap.isRecycled()) bitmap.recycle(); }
        ensureActive();
    }

    public static void validateReferences(Map<String, ?> configuration, Map<String, File> attachments) throws IOException {
        requireWorker();
        Object value = configuration.get(CustomFriendAvatarSettings.ENTRIES.id());
        if (value == null) return; // Legacy backups acquire the registered empty default.
        if (!(value instanceof String encoded)) throw new IOException("Invalid avatar mapping type");
        final Map<String, String> entries;
        try { entries = CustomFriendAvatarSettings.entries(encoded); }
        catch (IllegalArgumentException invalid) { throw new IOException("Invalid avatar mapping", invalid); }
        HashSet<String> checked = new HashSet<>();
        for (String reference : entries.values()) {
            if (!checked.add(reference)) continue;
            File file = attachments.get(reference.substring(PaymentMediaStore.PREFIX.length()));
            if (file == null) throw new IOException("Missing avatar attachment");
            validate(file);
        }
    }

    private static BitmapFactory.Options bounds(File file) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        if (options.outWidth <= 0 || options.outHeight <= 0) throw new IOException("Invalid avatar image bounds");
        return options;
    }
    private static void requireWorker() throws IOException {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IOException("Avatar media requires worker");
    }
    private static void ensureActive() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Avatar import cancelled");
    }
    /** Release every independent scratch resource; a cleanup failure never replaces the import failure. */
    private static Throwable cleanup(File raw, File normalized, Bitmap source, Bitmap square) {
        Throwable failure = null;
        for (Bitmap bitmap : new Bitmap[]{square == source ? null : square, source}) {
            if (bitmap == null) continue;
            try { if (!bitmap.isRecycled()) bitmap.recycle(); }
            catch (RuntimeException | Error error) {
                if (failure == null) failure = error; else failure.addSuppressed(error);
            }
        }
        for (File file : new File[]{raw, normalized}) {
            if (file == null) continue;
            try { deleteTemporary(file); }
            catch (IOException | RuntimeException | Error error) {
                if (failure == null) failure = error; else failure.addSuppressed(error);
            }
        }
        return failure;
    }
    private static void deleteTemporary(File file) throws IOException {
        if (file.exists() && !file.delete()) throw new IOException("Avatar scratch cleanup incomplete");
    }
    private static String digest(File file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = new FileInputStream(file)) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) { ensureActive(); digest.update(buffer, 0, count); }
            }
            char[] digits = "0123456789abcdef".toCharArray();
            StringBuilder result = new StringBuilder(64);
            for (byte value : digest.digest()) result.append(digits[(value & 255) >>> 4]).append(digits[value & 15]);
            return result.toString();
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    private static final class BoundedOutput extends FilterOutputStream {
        private final long maximum;
        private long written;
        BoundedOutput(OutputStream output, long maximum) { super(output); this.maximum = maximum; }
        @Override public void write(int value) throws IOException {
            reserve(1); out.write(value);
        }
        @Override public void write(byte[] bytes, int offset, int length) throws IOException {
            reserve(length); out.write(bytes, offset, length);
        }
        private void reserve(int count) throws IOException {
            ensureActive();
            if (count < 0 || written > maximum - count) throw new IOException("Avatar PNG byte capacity");
            written += count;
        }
    }
}
