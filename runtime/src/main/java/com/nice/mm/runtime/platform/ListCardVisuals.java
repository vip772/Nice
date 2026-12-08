package com.nice.mm.runtime.platform;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import java.lang.ref.WeakReference;

/** Shared homepage/Moments card optics. Owns no content, background, touch or native Z. */
public final class ListCardVisuals {
    public static final int FIRST = 1, LAST = 2, SINGLE = FIRST | LAST;
    private ListCardVisuals() { }

    public static final class Shadow extends Drawable {
        private static final int LAYERS = 6;
        private final WeakReference<? extends java.util.function.BooleanSupplier> owner;
        private final WeakReference<View> row;
        private final int strength;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path interior = new Path();
        private final RectF card = new RectF();
        private final RectF[] layers = new RectF[LAYERS];
        private final float[] radii = new float[LAYERS];
        private WeakReference<ViewGroup> host = new WeakReference<>(null);
        private boolean installed, closed;
        private int width, height, drawableAlpha = 255, edges = -1;
        private float radius = -1, density = -1;

        public Shadow(WeakReference<? extends java.util.function.BooleanSupplier> owner, View row, int strength) {
            this.owner = owner; this.row = new WeakReference<>(row); this.strength = strength;
            paint.setColor(0xff000000); paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < LAYERS; i++) layers[i] = new RectF();
        }
        public void attach(ViewGroup list) {
            if (installed && host.get() == list) {
                setBounds(0, 0, list.getWidth(), list.getHeight());
                return;
            }
            remove();
            host = new WeakReference<>(list);
            setBounds(0, 0, list.getWidth(), list.getHeight());
            installed = true; // add may mutate before throwing; retain exact removal responsibility.
            list.getOverlay().add(this);
        }
        public void geometry(int width, int height, int horizontal, int vertical, float radius, float density, int edges) {
            float x = Math.min(horizontal, width / 4), y = Math.min(vertical, height / 4);
            float rounded = Math.min(radius, (height - 2 * y) / 2f);
            if (this.width == width && this.height == height && this.radius == rounded && this.density == density && this.edges == edges) return;
            this.width = width; this.height = height; this.radius = rounded; this.density = density; this.edges = edges;
            float top = (edges & FIRST) != 0 ? y : -rounded;
            float bottom = (edges & LAST) != 0 ? height - y : height + rounded;
            card.set(x, top, width - x, bottom);
            interior.rewind(); interior.addRoundRect(card, rounded, rounded, Path.Direction.CW);
            float spread = strength * .75f * density, offset = strength * .2f * density;
            for (int i = 0; i < LAYERS; i++) {
                float edge = spread * (LAYERS - i) / LAYERS;
                // Extend each painted layer too, not only its interior exclusion. At a
                // joined edge the entire corner (including spread) must stay outside
                // this row; a per-row vertical shadow offset would reopen the seam.
                float layerTop = (edges & FIRST) != 0
                        ? y - edge + offset : -rounded - edge;
                float layerBottom = (edges & LAST) != 0
                        ? height - y + edge + offset : height + rounded + edge;
                layers[i].set(x - edge, layerTop, width - x + edge, layerBottom);
                radii[i] = rounded + edge;
            }
            ViewGroup list = host.get();
            if (list != null) setBounds(0, 0, list.getWidth(), list.getHeight());
            invalidateSelf();
        }
        @Override public void draw(Canvas canvas) {
            java.util.function.BooleanSupplier runtime = owner.get(); View view = row.get(); ViewGroup list = host.get();
            if (closed || !installed || runtime == null || !runtime.getAsBoolean() || view == null || list == null
                    || view.getParent() != list || !view.isAttachedToWindow() || view.getVisibility() != View.VISIBLE
                    || view.getAlpha() <= 0f || drawableAlpha == 0 || width <= 0 || height <= 0) return;
            // Translation/scroll follow native coordinates. Unsupported transient transforms do not
            // acquire background ownership or force another frame just for optional decoration.
            if (view.getAnimation() != null || view.getScaleX() != 1f || view.getScaleY() != 1f
                    || view.getRotation() != 0f || view.getRotationX() != 0f || view.getRotationY() != 0f) return;
            int saved = canvas.save();
            try {
                int left = list.getClipToPadding() ? list.getPaddingLeft() : 0;
                int top = list.getClipToPadding() ? list.getPaddingTop() : 0;
                int right = list.getWidth() - (list.getClipToPadding() ? list.getPaddingRight() : 0);
                int bottom = list.getHeight() - (list.getClipToPadding() ? list.getPaddingBottom() : 0);
                if (!canvas.clipRect(list.getScrollX() + left, list.getScrollY() + top,
                        list.getScrollX() + right, list.getScrollY() + bottom)) return;
                canvas.translate(view.getLeft() + view.getTranslationX(), view.getTop() + view.getTranslationY());
                // Never shade transparent content or neighbouring rows, including sticky native headers.
                if (!canvas.clipRect(0, 0, width, height) || !canvas.clipOutPath(interior)) return;
                float alpha = view.getAlpha() * drawableAlpha / 255f;
                for (int i = 0; i < LAYERS; i++) {
                    paint.setAlpha(Math.round((i + 1 + strength) * alpha));
                    canvas.drawRoundRect(layers[i], radii[i], radii[i], paint);
                }
            } finally { canvas.restoreToCount(saved); }
        }
        public boolean rowGone() { return row.get() == null; }
        private void remove() {
            ViewGroup list = host.get();
            if (installed && list != null) list.getOverlay().remove(this);
            installed = false; host.clear();
        }
        public void close() {
            if (!closed) {
                closed = true;
                invalidateSelf(); // Retire recorded commands even if overlay removal fails.
            }
            remove();
        }
        @Override public void setAlpha(int alpha) { drawableAlpha = Math.max(0, Math.min(255, alpha)); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @SuppressWarnings("deprecation")
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    public enum Highlight { NONE, DIRECTIONAL, RING }

    public static final class Border extends Drawable {
        private static final int DARK_GLASS_LIGHT = 0xb3ffffff;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rectangle = new RectF();
        private final RectF inner = new RectF();
        private int horizontal, vertical, color, drawableAlpha = 255;
        private float radius, density;
        private Highlight highlight = Highlight.NONE;
        private boolean dark;
        private int edges;
        private Shader lighting;
        public Border() { paint.setStyle(Paint.Style.STROKE); }
        public void configure(int horizontal, int vertical, float radius, float density, int color,
                              Highlight highlight, boolean dark, int edges) {
            this.horizontal = horizontal; this.vertical = vertical; this.radius = radius;
            this.density = density; this.color = color; this.highlight = highlight; this.dark = dark; this.edges = edges;
            onBoundsChange(getBounds());
            invalidateSelf();
        }
        @Override protected void onBoundsChange(Rect bounds) {
            float half = density / 2f;
            int x = Math.min(horizontal, bounds.width() / 4), y = Math.min(vertical, bounds.height() / 4);
            float rounded = Math.min(radius, (bounds.height() - 2 * y) / 2f);
            rectangle.set(x + half, (edges & FIRST) != 0 ? y + half : -rounded,
                    bounds.right - x - half, (edges & LAST) != 0
                            ? bounds.bottom - y - half : bounds.bottom + rounded);
            inner.set(rectangle.left + 2 * density, rectangle.top + 2 * density,
                    rectangle.right - 2 * density, rectangle.bottom - 2 * density);
            // Only geometry/configuration changes allocate a shader, never bind/draw.
            // Joined sides need the same light at both ends of every row. A vertical
            // gradient restarting per row creates a bright/dark seam even without a gap.
            boolean joined = edges != SINGLE;
            lighting = highlight == Highlight.DIRECTIONAL && !rectangle.isEmpty() ? new LinearGradient(
                    joined ? rectangle.left : 0, joined ? 0 : rectangle.top,
                    joined ? rectangle.right : 0, joined ? 0 : rectangle.bottom,
                    new int[]{dark ? DARK_GLASS_LIGHT : 0xe6ffffff, 0x10ffffff, dark ? 0x70000000 : 0x48000000},
                    new float[]{0, .45f, 1}, Shader.TileMode.CLAMP) : null;
        }
        @Override public void draw(Canvas canvas) {
            if (rectangle.isEmpty()) return;
            float rounded = Math.min(radius, edges == SINGLE
                    ? rectangle.height() / 2f
                    : (getBounds().height() - 2 * Math.min(vertical, getBounds().height() / 4)) / 2f);
            paint.setShader(null); paint.setStrokeWidth(density); paint.setColor(color);
            paint.setAlpha(Math.round((color >>> 24) * drawableAlpha / 255f));
            canvas.drawRoundRect(rectangle, rounded, rounded, paint);
            if (lighting != null || highlight == Highlight.RING) {
                // The ring uses the bright edge's tint along the whole perimeter, without a shader.
                float lightAlpha = highlight == Highlight.RING ? (DARK_GLASS_LIGHT >>> 24) / 255f : 1f;
                paint.setColor(0xffffffff);
                paint.setAlpha(Math.round(lightAlpha * drawableAlpha));
                paint.setShader(lighting);
                canvas.drawRoundRect(rectangle, rounded, rounded, paint);
                if (!inner.isEmpty()) {
                    paint.setAlpha(Math.round(72 * lightAlpha * drawableAlpha / 255f)); paint.setStrokeWidth(3 * density);
                    float innerRadius = Math.max(0, rounded - 2 * density);
                    canvas.drawRoundRect(inner, innerRadius, innerRadius, paint);
                }
                paint.setShader(null);
            }
        }
        @Override public void setAlpha(int alpha) { drawableAlpha = Math.max(0, Math.min(255, alpha)); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @SuppressWarnings("deprecation")
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
