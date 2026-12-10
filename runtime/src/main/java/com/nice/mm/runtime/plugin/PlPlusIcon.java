package com.nice.mm.runtime.plugin;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import com.nice.mm.core.feature.ScriptPluginSettings;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/** Decode once on the registering plugin worker, never in an adapter callback. */
final class PlPlusIcon extends Drawable {
    private static final int MAX_SOURCE_EDGE = 512;
    private final WeakReference<Bitmap> bitmap;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);

    PlPlusIcon(Bitmap bitmap) { this.bitmap = new WeakReference<>(bitmap); }

    private static Path input(PluginOwner owner, PluginFiles files, String name) throws IOException {
        Path declared = owner.plSourceDirectory();
        if (!Files.isDirectory(declared, LinkOption.NOFOLLOW_LINKS)) throw new IOException("PL plus source directory");
        Path source = declared.toRealPath(), requested = Path.of(name);
        if (requested.isAbsolute()) {
            if (requested.startsWith(declared)) requested = declared.relativize(requested);
            else if (requested.startsWith(source)) requested = source.relativize(requested);
            else return files.mediaInput(name);
        }
        Path resource = PluginFiles.child(source, requested.toString());
        if (!Path.of(name).isAbsolute() && Files.notExists(resource, LinkOption.NOFOLLOW_LINKS)) return files.mediaInput(name);
        if (!Files.isRegularFile(resource, LinkOption.NOFOLLOW_LINKS)) throw new IOException("PL plus icon file type");
        return resource;
    }

    static Bitmap read(PluginOwner owner, PluginFiles files, String path) throws IOException {
        var input = input(owner, files, path);
        int cap = ScriptPluginSettings.PLUS_MENU_ICON_INPUT_BYTES;
        byte[] data = new byte[cap + 1];
        int size = 0;
        try (InputStream stream = Files.newInputStream(input, LinkOption.NOFOLLOW_LINKS)) {
            while (size < data.length) {
                int n = stream.read(data, size, data.length - size);
                if (n < 0) break;
                size += n;
            }
        }
        if (size == 0 || size > cap) throw new IOException("PL plus icon input limit");
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, size, options);
        int edge = Math.max(options.outWidth, options.outHeight);
        if (options.outWidth < 1 || options.outHeight < 1 || edge > MAX_SOURCE_EDGE
                || !("image/png".equals(options.outMimeType) || "image/jpeg".equals(options.outMimeType)
                    || "image/webp".equals(options.outMimeType))) throw new IOException("PL plus icon format or dimensions");
        int sample = 1;
        while (edge > sample * ScriptPluginSettings.PLUS_MENU_ICON_EDGE) sample *= 2;
        options.inJustDecodeBounds = false;
        options.inSampleSize = sample;
        options.inScaled = false;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap value = BitmapFactory.decodeByteArray(data, 0, size, options);
        int max = ScriptPluginSettings.PLUS_MENU_ICON_EDGE;
        if (value == null || value.getWidth() > max || value.getHeight() > max
                || value.getAllocationByteCount() > max * max * 4) {
            if (value != null) value.recycle(); // This rejected bitmap has never reached a view.
            throw new IOException("PL plus icon pixel limit");
        }
        return value;
    }

    @Override public void draw(Canvas canvas) {
        Bitmap value = bitmap.get();
        if (value != null) canvas.drawBitmap(value, null, getBounds(), paint);
    }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @SuppressWarnings("deprecation")
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { Bitmap value = bitmap.get(); return value == null ? -1 : value.getWidth(); }
    @Override public int getIntrinsicHeight() { Bitmap value = bitmap.get(); return value == null ? -1 : value.getHeight(); }
}
