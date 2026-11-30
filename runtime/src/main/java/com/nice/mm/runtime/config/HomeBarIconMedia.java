package com.nice.mm.runtime.config;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Looper;
import com.nice.mm.core.feature.FloatingHomeBarSettings;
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

/** Worker-only, content-addressed PNG icons for the floating home bar. */
public final class HomeBarIconMedia {
    private static final byte[] PNG_SIGNATURE = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
    /** A larger source is allowed so it can be sampled before allocating a bitmap. */
    private static final long MAX_SOURCE_BYTES = FloatingHomeBarSettings.MAX_ICON_BYTES * 8L;
    private static final int MAX_DECODED_BYTES = 4 * FloatingHomeBarSettings.MAX_ICON_DIMENSION
            * FloatingHomeBarSettings.MAX_ICON_DIMENSION;

    private HomeBarIconMedia() { }

    /** Imports only PNG documents. Work must not run on the main thread. */
    public static String importDocument(Context context, Uri uri) throws IOException {
        requireWorker();
        File source = File.createTempFile("nice-home-bar-icon-source-", ".png", context.getCacheDir());
        File normalized = null;
        Bitmap decoded = null;
        Bitmap scaled = null;
        Throwable failure = null;
        try {
            copySource(context, uri, source);
            BitmapFactory.Options bounds = bounds(source);
            requirePng(bounds);
            int sample = sampleSize(bounds.outWidth, bounds.outHeight);
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            options.inScaled = false;
            ensureActive();
            decoded = BitmapFactory.decodeFile(source.getAbsolutePath(), options);
            if (decoded == null || decoded.isRecycled() || decoded.getWidth() <= 0 || decoded.getHeight() <= 0)
                throw new IOException("Invalid home bar icon PNG");
            scaled = fit(decoded);
            normalized = File.createTempFile("nice-home-bar-icon-", ".png", context.getCacheDir());
            try (FileOutputStream file = new FileOutputStream(normalized);
                    OutputStream output = new BoundedOutput(file, FloatingHomeBarSettings.MAX_ICON_BYTES)) {
                if (!scaled.compress(Bitmap.CompressFormat.PNG, 100, output))
                    throw new IOException("Home bar icon PNG encoding failed");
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
            Throwable cleanup = cleanup(source, normalized, decoded, scaled);
            if (cleanup != null) {
                if (failure != null) failure.addSuppressed(cleanup);
                else if (cleanup instanceof IOException error) throw error;
                else if (cleanup instanceof RuntimeException error) throw error;
                else throw (Error) cleanup;
            }
        }
    }

    /** Validates a staged or restored file without changing its aspect ratio or alpha. */
    public static void validate(File file) throws IOException {
        requireWorker();
        ensureActive();
        if (!file.isFile() || file.length() <= 0 || file.length() > FloatingHomeBarSettings.MAX_ICON_BYTES)
            throw new IOException("Home bar icon capacity");
        try (InputStream input = new FileInputStream(file)) {
            for (byte expected : PNG_SIGNATURE) if (input.read() != (expected & 255))
                throw new IOException("Home bar icon PNG required");
        }
        BitmapFactory.Options bounds = bounds(file);
        requirePng(bounds);
        if (bounds.outWidth > FloatingHomeBarSettings.MAX_ICON_DIMENSION
                || bounds.outHeight > FloatingHomeBarSettings.MAX_ICON_DIMENSION)
            throw new IOException("Home bar icon dimensions");
        Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), new BitmapFactory.Options());
        if (bitmap == null || bitmap.isRecycled()) throw new IOException("Invalid home bar icon PNG");
        try {
            if (bitmap.getWidth() != bounds.outWidth || bitmap.getHeight() != bounds.outHeight
                    || bitmap.getAllocationByteCount() > MAX_DECODED_BYTES)
                throw new IOException("Home bar icon decoded capacity");
        } finally { if (!bitmap.isRecycled()) bitmap.recycle(); }
        ensureActive();
    }

    /** Extracts only *_icon fields; labels and other arbitrary strings never create media dependencies. */
    public static void validateReferences(Map<String, ?> configuration, Map<String, File> attachments)
            throws IOException {
        requireWorker();
        HashSet<String> checked = new HashSet<>();
        for (FloatingHomeBarSettings.Slot slot : FloatingHomeBarSettings.SLOTS) {
            Object value = configuration.get(slot.icon().id());
            if (value == null) continue;
            if (!(value instanceof String reference) || !slot.icon().accepts(reference))
                throw new IOException("Invalid home bar icon reference");
            if (reference.isEmpty() || !checked.add(reference)) continue;
            if (!reference.startsWith(PaymentMediaStore.PREFIX)) throw new IOException("Invalid home bar icon reference");
            File file = attachments.get(reference.substring(PaymentMediaStore.PREFIX.length()));
            if (file == null) throw new IOException("Missing home bar icon attachment");
            validate(file);
        }
    }

    private static void copySource(Context context, Uri uri, File destination) throws IOException {
        try (InputStream input = context.getContentResolver().openInputStream(uri);
                FileOutputStream output = new FileOutputStream(destination)) {
            if (input == null) throw new IOException("Home bar icon document unavailable");
            byte[] block = new byte[8192];
            long total = 0;
            int count;
            while ((count = input.read(block)) != -1) {
                ensureActive();
                total += count;
                if (total > MAX_SOURCE_BYTES) throw new IOException("Home bar icon source capacity");
                output.write(block, 0, count);
            }
            if (total == 0) throw new IOException("Empty home bar icon document");
            output.getFD().sync();
        }
    }

    private static BitmapFactory.Options bounds(File file) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        if (options.outWidth <= 0 || options.outHeight <= 0) throw new IOException("Invalid home bar icon bounds");
        return options;
    }

    private static void requirePng(BitmapFactory.Options options) throws IOException {
        if (!"image/png".equals(options.outMimeType)) throw new IOException("PNG image required");
    }

    private static int sampleSize(int width, int height) {
        int sample = 1;
        while (width / sample > FloatingHomeBarSettings.MAX_ICON_DIMENSION
                || height / sample > FloatingHomeBarSettings.MAX_ICON_DIMENSION) {
            if (sample > (Integer.MAX_VALUE >>> 1)) return Integer.MAX_VALUE;
            sample <<= 1;
        }
        return sample;
    }

    private static Bitmap fit(Bitmap source) throws IOException {
        if (source.getWidth() <= FloatingHomeBarSettings.MAX_ICON_DIMENSION
                && source.getHeight() <= FloatingHomeBarSettings.MAX_ICON_DIMENSION) return source;
        float factor = Math.min(
                FloatingHomeBarSettings.MAX_ICON_DIMENSION / (float) source.getWidth(),
                FloatingHomeBarSettings.MAX_ICON_DIMENSION / (float) source.getHeight());
        int width = Math.max(1, Math.round(source.getWidth() * factor));
        int height = Math.max(1, Math.round(source.getHeight() * factor));
        Bitmap scaled = Bitmap.createScaledBitmap(source, width, height, true);
        if (scaled == null || scaled.isRecycled()) throw new IOException("Home bar icon resize failed");
        return scaled;
    }

    private static void requireWorker() throws IOException {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IOException("Home bar icon requires worker");
    }
    private static void ensureActive() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Home bar icon import cancelled");
    }

    private static Throwable cleanup(File source, File normalized, Bitmap decoded, Bitmap scaled) {
        Throwable failure = null;
        for (Bitmap bitmap : new Bitmap[]{scaled == decoded ? null : scaled, decoded}) {
            if (bitmap == null) continue;
            try { if (!bitmap.isRecycled()) bitmap.recycle(); }
            catch (RuntimeException | Error error) {
                if (failure == null) failure = error; else failure.addSuppressed(error);
            }
        }
        for (File file : new File[]{source, normalized}) {
            if (file == null) continue;
            try { if (file.exists() && !file.delete()) throw new IOException("Home bar icon scratch cleanup incomplete"); }
            catch (IOException | RuntimeException | Error error) {
                if (failure == null) failure = error; else failure.addSuppressed(error);
            }
        }
        return failure;
    }

    private static String digest(File file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = new FileInputStream(file)) {
                byte[] block = new byte[8192];
                int count;
                while ((count = input.read(block)) != -1) { ensureActive(); digest.update(block, 0, count); }
            }
            StringBuilder result = new StringBuilder(64);
            for (byte value : digest.digest()) result.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
            return result.toString();
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    private static final class BoundedOutput extends FilterOutputStream {
        private final long maximum;
        private long written;
        BoundedOutput(OutputStream output, long maximum) { super(output); this.maximum = maximum; }
        @Override public void write(int value) throws IOException { reserve(1); out.write(value); }
        @Override public void write(byte[] bytes, int offset, int length) throws IOException {
            reserve(length); out.write(bytes, offset, length);
        }
        private void reserve(int count) throws IOException {
            ensureActive();
            if (count < 0 || written > maximum - count) throw new IOException("Home bar icon PNG capacity");
            written += count;
        }
    }
}
