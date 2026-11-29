package com.nice.mm.runtime.host.customnotification;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.SystemClock;
import com.nice.mm.core.feature.FeatureContext;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.security.MessageDigest;
import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.List;

/** 64 x 256KiB live bitmap ledger. Lookup eviction never releases a published bitmap's charge.
 * One serial worker owns <=1MiB encoded scratch and one <=256KiB unpublished decode.
 */
final class CustomNotificationImages implements com.nice.mm.core.lifecycle.DeferredCleanup {
    private final FeatureContext feature;
    private final CustomNotificationAccount account;
    private static final int MAX_IMAGES = com.nice.mm.core.feature.CustomNotificationSettings.MAX_IMAGES;
    private static final long IMAGE_BYTES = com.nice.mm.core.feature.CustomNotificationSettings.SINGLE_IMAGE_BYTES;
    private final com.nice.mm.core.lifecycle.BudgetCache<Long, WeakReference<Bitmap>> cache;
    private final LinkedHashMap<String, Bitmap> lookup = new LinkedHashMap<>(64);
    private volatile boolean closed;
    private int loading;
    private long sequence;
    private volatile HttpURLConnection connection;
    private String root;
    CustomNotificationImages(FeatureContext feature, CustomNotificationAccount account) throws Exception {
        this.feature = feature; this.account = account;
        feature.own(this);
        cache = feature.cache(this);
    }
    Bitmap load(String talker) throws Exception {
        synchronized (this) { if (closed) return null; loading++; }
        try { return loadInternal(talker); }
        finally { synchronized (this) { loading--; } }
    }
    private Bitmap loadInternal(String talker) throws Exception {
        account.verify();
        synchronized (this) {
            Bitmap hit = lookup.get(talker);
            if (hit != null && !hit.isRecycled()) return hit;
            lookup.remove(talker);
            reapLocked();
        }
        List<String> urls = account.read("SELECT substr(reserved1,1,4097),substr(reserved2,1,4097) FROM img_flag WHERE username=? LIMIT 1",
                new String[]{talker}, row -> row.moveToFirst() ? List.of(text(row, 0), text(row, 1)) : List.of());
        for (String url : urls) {
            Bitmap result = decode(url);
            if (result != null) return keep(talker, result);
        }
        if (root == null) root = account.avatarRoot();
        if (root.isEmpty()) return null;
        byte[] digest = MessageDigest.getInstance("MD5").digest(talker.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        StringBuilder hash = new StringBuilder(32);
        for (byte value : digest) hash.append(Character.forDigit(value >>> 4 & 15, 16)).append(Character.forDigit(value & 15, 16));
        String folder = root + '/' + hash.substring(0, 2) + '/' + hash.substring(2, 4) + "/user_";
        for (String path : new String[]{folder + hash + ".png", folder + "hd_" + hash + ".png"}) {
            Bitmap result = decode(path);
            if (result != null) return keep(talker, result);
        }
        return null;
    }
    private static String text(android.database.Cursor row, int index) {
        return CustomNotificationMessageObserver.bounded(row.isNull(index) ? "" : row.getString(index), 4096);
    }
    private Bitmap keep(String talker, Bitmap image) throws Exception {
        boolean admitted = false;
        try {
            account.verify();
            synchronized (this) {
                if (closed || !feature.isActive()) return null;
                Bitmap existing = lookup.get(talker);
                if (existing != null && !existing.isRecycled()) return existing;
                lookup.remove(talker);
                reapLocked();
                // Drop only lookup ownership. Binder/Notification/shape aliases still owe a slot.
                if (cache.size() >= MAX_IMAGES && !lookup.isEmpty())
                    lookup.remove(lookup.keySet().iterator().next());
                reapLocked();
                if (cache.size() >= MAX_IMAGES) {
                    feature.report(new java.util.concurrent.RejectedExecutionException("Notification live image capacity"));
                    return null;
                }
                try { cache.put(++sequence, new WeakReference<>(image), IMAGE_BYTES); }
                catch (java.util.concurrent.RejectedExecutionException full) { feature.report(full); return null; }
                lookup.put(talker, image);
                admitted = true;
                return image;
            }
        } finally {
            // A rejected decode has never escaped this owner and is safe to reclaim immediately.
            if (!admitted && !image.isRecycled()) image.recycle();
        }
    }
    private void reapLocked() {
        if (cache == null) return; // Ownership rejection may close us before cache registration.
        try { cache.removeIf((key, reference) -> {
            Bitmap image = reference.get();
            return image == null || image.isRecycled();
        }); }
        catch (Exception failure) { feature.report(failure); }
    }
    private Bitmap decode(String source) {
        if (closed || !feature.isActive() || source.isBlank()) return null;
        HttpURLConnection request = null;
        try {
            InputStream input;
            if (source.startsWith("https://") || source.startsWith("http://")) {
                URI uri = URI.create(source);
                request = (HttpURLConnection) uri.toURL().openConnection();
                request.setConnectTimeout(2000); request.setReadTimeout(2000); request.setInstanceFollowRedirects(false);
                connection = request;
                if (closed || !feature.isActive() || request.getResponseCode() != 200
                        || request.getContentLengthLong() > 1024 * 1024) return null;
                input = request.getInputStream();
            } else {
                File file = new File(source);
                if (!file.isFile() || file.length() > 1024 * 1024) return null;
                input = new FileInputStream(file);
            }
            byte[] bytes = new byte[1024 * 1024];
            int count = 0;
            long deadline = SystemClock.elapsedRealtime() + 3000;
            try (input) {
                while (count < bytes.length) {
                    if (closed || !feature.isActive() || SystemClock.elapsedRealtime() > deadline) return null;
                    int read = input.read(bytes, count, bytes.length - count);
                    if (read < 0) break;
                    if (read == 0) continue;
                    count += read;
                }
                if (count == bytes.length && input.read() != -1) return null;
            }
            if (count == 0 || closed || !feature.isActive()) return null;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, count, options);
            if (options.outWidth <= 0 || options.outHeight <= 0 || options.outWidth > 8192 || options.outHeight > 8192) return null;
            options.inSampleSize = 1;
            while ((options.outWidth + options.inSampleSize - 1) / options.inSampleSize > 256
                    || (options.outHeight + options.inSampleSize - 1) / options.inSampleSize > 256) options.inSampleSize *= 2;
            options.inJustDecodeBounds = false; options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap result = BitmapFactory.decodeByteArray(bytes, 0, count, options);
            if (result != null && result.getAllocationByteCount() > IMAGE_BYTES) {
                result.recycle(); return null;
            }
            return result;
        } catch (Exception ignored) { return null; }
        finally { connection = null; if (request != null) request.disconnect(); }
    }
    public void close() {
        closed = true;
        HttpURLConnection request = connection;
        if (request != null) request.disconnect();
        synchronized (this) { lookup.clear(); root = null; reapLocked(); }
    }
    public synchronized boolean cleanupComplete() {
        reapLocked();
        return closed && loading == 0 && (cache == null || cache.size() == 0);
    }
}
