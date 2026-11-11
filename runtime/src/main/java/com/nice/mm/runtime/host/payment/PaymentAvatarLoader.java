package com.nice.mm.runtime.host.payment;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.HostEnvironment;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;

/** Worker-only bounded avatar fetch. No persistent image cache or private executor. */
public final class PaymentAvatarLoader {
    private final FeatureContext owner;
    private final PaymentDirectory directory;
    public PaymentAvatarLoader(FeatureContext owner) throws Exception {
        this.owner = owner;
        directory = new PaymentDirectory(owner);
    }
    public Bitmap load(String talker) throws Exception {
        HostEnvironment.requireWorker();
        if (!owner.isActive() || talker == null || talker.isEmpty()) return null;
        String url = directory.avatarUrl(talker);
        if (url.isEmpty()) return null;
        URI uri = URI.create(url);
        if (!"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme())) return null;
        HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
        connection.setConnectTimeout(2000); connection.setReadTimeout(2000);
        connection.setInstanceFollowRedirects(false);
        byte[] bytes;
        try {
            if (!owner.isActive() || connection.getResponseCode() != 200) return null;
            if (connection.getContentLengthLong() > 1024 * 1024) return null;
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192]; int count;
                long deadline = android.os.SystemClock.elapsedRealtime() + 3000;
                while ((count = input.read(buffer)) != -1) {
                    if (!owner.isActive() || output.size() + count > 1024 * 1024
                            || android.os.SystemClock.elapsedRealtime() > deadline) return null;
                    output.write(buffer, 0, count);
                }
                bytes = output.toByteArray();
            }
        } finally { connection.disconnect(); }
        directory.verifyAccount();
        if (!owner.isActive()) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        if (options.outWidth <= 0 || options.outHeight <= 0 || options.outWidth > 8192 || options.outHeight > 8192) return null;
        options.inSampleSize = 1;
        while (options.outWidth / options.inSampleSize > 256 || options.outHeight / options.inSampleSize > 256)
            options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        return owner.isActive() ? BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options) : null;
    }
}