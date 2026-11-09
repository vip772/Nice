package com.nice.mm.runtime.platform;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import com.nice.mm.core.feature.FeatureContext;
import java.lang.ref.WeakReference;
import java.util.ArrayList;

/** At most 64 weak row overlays per generation; detach hides overlays; close removes listeners and restores padding. */
public final class AvatarBadge implements AutoCloseable {
    private final FeatureContext context;
    private final FeatureUi ui;
    private final ArrayList<WeakReference<Decoration>> rows = new ArrayList<>();
    private volatile boolean closed;
    public AvatarBadge(FeatureContext context, FeatureUi ui) throws Exception {
        this.context = context;
        this.ui = ui;
        context.own(this);
    }
    public void bind(ViewGroup row, View avatar, String label, boolean above, int[] colors) {
        if (closed || !context.isActive()) return;
        rows.removeIf(reference -> reference.get() == null || reference.get().closed);
        for (WeakReference<Decoration> reference : rows) {
            Decoration item = reference.get();
            if (item != null && item.row.get() == row) {
                if (item.avatar.get() == avatar) { item.update(label, above, colors); return; }
                item.close();
            }
        }
        if (label.isEmpty()) return;
        if (rows.size() >= 64) {
            for (WeakReference<Decoration> reference : rows) {
                Decoration old = reference.get();
                if (old != null && old.row.get() != null && !old.row.get().isAttachedToWindow()) {
                    old.close(); break;
                }
            }
            rows.removeIf(reference -> reference.get() == null || reference.get().closed);
            if (rows.size() >= 64) return;
        }
        Decoration decoration = new Decoration(row, avatar);
        rows.add(new WeakReference<>(decoration));
        decoration.update(label, above, colors);
    }
    @Override public void close() {
        closed = true;
        // UI cleanup is not generation-guarded: disabled generations still have to release overlays.
        ui.cleanup(() -> {
            for (WeakReference<Decoration> reference : rows) {
                Decoration decoration = reference.get();
                if (decoration != null) decoration.close();
            }
            rows.clear();
        });
    }
    private static final class Decoration extends Drawable implements View.OnLayoutChangeListener, View.OnAttachStateChangeListener {
        private final WeakReference<ViewGroup> row;
        private final WeakReference<View> avatar;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect rect = new Rect();
        private final int left, top, right, bottom, reserve;
        private String label = "";
        private boolean above;
        private float center, baseline;
        private boolean closed;
        Decoration(ViewGroup row, View avatar) {
            this.row = new WeakReference<>(row);
            this.avatar = new WeakReference<>(avatar);
            left = row.getPaddingLeft(); top = row.getPaddingTop();
            right = row.getPaddingRight(); bottom = row.getPaddingBottom();
            paint.setTextSize(10 * row.getResources().getDisplayMetrics().scaledDensity);
            paint.setTextAlign(Paint.Align.CENTER);
            reserve = (int) Math.ceil(paint.getFontMetrics().descent - paint.getFontMetrics().ascent +
                    3 * row.getResources().getDisplayMetrics().density);
            row.getOverlay().add(this);
            row.addOnLayoutChangeListener(this);
            avatar.addOnLayoutChangeListener(this);
            row.addOnAttachStateChangeListener(this);
        }
        void update(String value, boolean above, int[] colors) {
            if (closed) return;
            ViewGroup root = row.get();
            if (root == null) return;
            boolean changed = !label.equals(value) || this.above != above;
            label = value; this.above = above;
            int newTop = top + (above && !value.isEmpty() ? reserve : 0);
            int newBottom = bottom + (!above && !value.isEmpty() ? reserve : 0);
            if (root.getPaddingTop() != newTop || root.getPaddingBottom() != newBottom)
                root.setPadding(left, newTop, right, newBottom);
            if (changed || paint.getShader() == null) {
                float width = Math.max(1, paint.measureText(label));
                paint.setShader(new LinearGradient(-width / 2, 0, width / 2, 0, colors, null, Shader.TileMode.CLAMP));
                place();
            }
        }
        private void place() {
            ViewGroup root = row.get(); View image = avatar.get();
            if (root == null || image == null || closed) return;
            rect.set(0, 0, image.getWidth(), image.getHeight());
            try { root.offsetDescendantRectToMyCoords(image, rect); }
            catch (IllegalArgumentException detached) { close(); return; }
            center = rect.exactCenterX();
            baseline = above ? rect.top - paint.getFontMetrics().descent - 2 :
                    rect.bottom - paint.getFontMetrics().ascent + 2;
            setBounds(0, 0, root.getWidth(), root.getHeight());
            invalidateSelf();
        }
        @Override public void draw(Canvas canvas) {
            if (closed || label.isEmpty()) return;
            canvas.save(); canvas.translate(center, 0); canvas.drawText(label, 0, baseline, paint); canvas.restore();
        }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) { place(); }
        @Override public void onViewAttachedToWindow(View view) {
            ViewGroup root = row.get();
            if (!closed && root != null) { root.getOverlay().add(this); place(); }
        }
        @Override public void onViewDetachedFromWindow(View view) {
            ViewGroup root = row.get();
            if (root != null) root.getOverlay().remove(this);
        }
        void close() {
            if (closed) return;
            closed = true;
            ViewGroup root = row.get(); View image = avatar.get();
            if (root != null) {
                root.getOverlay().remove(this); root.removeOnLayoutChangeListener(this);
                root.removeOnAttachStateChangeListener(this); root.setPadding(left, top, right, bottom);
            }
            if (image != null) image.removeOnLayoutChangeListener(this);
            row.clear(); avatar.clear();
        }
    }
}
