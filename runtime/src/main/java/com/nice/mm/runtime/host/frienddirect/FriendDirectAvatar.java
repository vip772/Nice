package com.nice.mm.runtime.host.frienddirect;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import com.nice.mm.runtime.host.HostEnvironment;
import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.function.BooleanSupplier;

/** Same bounded fetch/decode path as Nice payment/ranking avatars, on the feature's one worker slot. */
final class FriendDirectAvatar {
    static final int SIDE = 96;
    static final int BITMAP_BYTES = SIDE * SIDE * 4;
    private static final int MAX_BYTES = 1024 * 1024;
    private FriendDirectAvatar() { }

    static Bitmap load(FriendDirectStore store, String id, BooleanSupplier current) throws Exception {
        HostEnvironment.requireWorker();
        if (!active(current)) return null;
        String address = store.avatar(id);
        if (address.isBlank()) return null;
        URI uri = URI.create(address);
        if (!"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme())) return null;
        HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(2000);
        connection.setReadTimeout(2000);
        byte[] data;
        try {
            if (!active(current) || connection.getResponseCode() != 200 || connection.getContentLengthLong() > MAX_BYTES)
                return null;
            try (var input = connection.getInputStream(); var output = new ByteArrayOutputStream(MAX_BYTES)) {
                byte[] buffer = new byte[8192];
                long deadline = System.nanoTime() + 3_000_000_000L;
                int count;
                while ((count = input.read(buffer)) >= 0) {
                    if (!active(current) || System.nanoTime() > deadline || count > MAX_BYTES - output.size()) return null;
                    output.write(buffer, 0, count);
                }
                data = output.toByteArray();
            }
        } finally { connection.disconnect(); }
        if (!active(current)) return null;
        store.requireCurrent();
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, options);
        if (options.outWidth < 1 || options.outHeight < 1 || options.outWidth > 8192 || options.outHeight > 8192) return null;
        options.inSampleSize = 1;
        while ((options.outWidth + options.inSampleSize - 1) / options.inSampleSize > SIDE ||
                (options.outHeight + options.inSampleSize - 1) / options.inSampleSize > SIDE) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        options.inScaled = false;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap result = BitmapFactory.decodeByteArray(data, 0, data.length, options);
        if (result == null) return null;
        if (!active(current) || result.getWidth() > SIDE || result.getHeight() > SIDE || result.getAllocationByteCount() > BITMAP_BYTES) {
            result.recycle();
            return null;
        }
        return result;
    }
    private static boolean active(BooleanSupplier current) {
        return !Thread.currentThread().isInterrupted() && current.getAsBoolean();
    }
}
