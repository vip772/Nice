package com.nice.mm.runtime.platform;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import com.nice.mm.core.feature.FeatureContext;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
/** Up to 64 weak bindings; no animation, polling, root alpha changes or message mutation. */
public final class RecallBadge implements AutoCloseable {
    private final FeatureContext context;
    private final FeatureUi ui;
    private final RecallRecords records;
    private final ArrayList<WeakReference<Binding>> rows = new ArrayList<>();
    private volatile boolean closed;
    public RecallBadge(FeatureContext context, FeatureUi ui, RecallRecords records) throws Exception {
        this.context = context; this.ui = ui; this.records = records; context.own(this);
    }
    public void bind(ViewGroup row, View content, String talker, long id, long serverId, boolean outgoing) {
        rows.removeIf(reference -> reference.get() == null || reference.get().closed);
        for (WeakReference<Binding> reference : rows) {
            Binding previous = reference.get();
            if (previous != null && previous.row.get() == row) previous.close();
        }
        rows.removeIf(reference -> reference.get() == null || reference.get().closed);
        if (closed || !context.isActive() || rows.size() >= 64 || content == null || content == row ||
                talker == null || talker.isBlank() || talker.length() > 256) return;
        Binding binding = new Binding(row, content, talker, id, serverId, outgoing);
        rows.add(new WeakReference<>(binding)); binding.refresh();
    }
    public void refresh() {
        if (closed || !context.isActive()) return;
        for (WeakReference<Binding> reference : rows) { Binding binding = reference.get(); if (binding != null) binding.refresh(); }
    }
    @Override public void close() {
        closed = true;
        ui.cleanup(() -> {
            for (WeakReference<Binding> reference : rows) { Binding binding = reference.get(); if (binding != null) binding.close(); }
            rows.clear();
        });
    }
    private final class Binding extends Drawable implements View.OnLayoutChangeListener, View.OnAttachStateChangeListener {
        final WeakReference<ViewGroup> row;
        final WeakReference<View> content;
        final String talker;
        final long id, serverId;
        final boolean outgoing;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final int[] rowPosition = new int[2], contentPosition = new int[2];
        float originalAlpha;
        boolean shown, closed;
        Binding(ViewGroup row, View content, String talker, long id, long serverId, boolean outgoing) {
            this.row = new WeakReference<>(row); this.content = new WeakReference<>(content);
            this.talker = talker; this.id = id; this.serverId = serverId; this.outgoing = outgoing;
            paint.setColor(Color.rgb(229, 57, 53)); paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
            row.addOnAttachStateChangeListener(this); row.addOnLayoutChangeListener(this);
        }
        void refresh() {
            ViewGroup root = row.get(); View target = content.get();
            boolean next = !closed && !RecallBadge.this.closed && context.isActive() && root != null && target != null &&
                    root.isAttachedToWindow() && records.contains(talker, id, serverId);
            if (next != shown && root != null && target != null) {
                if (next) { originalAlpha = target.getAlpha(); target.setAlpha(originalAlpha * .5f); root.getOverlay().add(this); }
                else { target.setAlpha(originalAlpha); root.getOverlay().remove(this); }
                shown = next;
            }
            if (shown && root != null) { setBounds(0, 0, root.getWidth(), root.getHeight()); invalidateSelf(); }
        }
        void close() {
            if (closed) return;
            closed = true; refresh(); ViewGroup root = row.get();
            if (root != null) { root.removeOnAttachStateChangeListener(this); root.removeOnLayoutChangeListener(this); root.getOverlay().remove(this); }
        }
        @Override public void draw(Canvas canvas) {
            ViewGroup root = row.get(); View target = content.get();
            if (!shown || closed || !context.isActive() || root == null || target == null || !root.isShown() || !target.isShown()) return;
            float density = root.getResources().getDisplayMetrics().density;
            float size = Math.min(18 * density, Math.min(root.getWidth(), target.getHeight()));
            if (size <= 0) return;
            root.getLocationOnScreen(rowPosition); target.getLocationOnScreen(contentPosition);
            float left = contentPosition[0] - rowPosition[0];
            float x = outgoing ? left - 4 * density - size : left + target.getWidth() + 4 * density;
            x = Math.max(0, Math.min(root.getWidth() - size, x));
            float y = Math.max(0, Math.min(root.getHeight() - size, contentPosition[1] - rowPosition[1] + target.getHeight() - size));
            int saved = canvas.save(); canvas.translate(x, y); canvas.scale(size, size);
            paint.setStrokeWidth(1.6f * density / size);
            canvas.drawLine(.16f, .24f, .84f, .24f, paint);
            canvas.drawLine(.37f, .22f, .37f, .12f, paint);
            canvas.drawLine(.37f, .12f, .63f, .12f, paint);
            canvas.drawLine(.63f, .12f, .63f, .22f, paint);
            canvas.drawRoundRect(.25f, .31f, .75f, .88f, .06f, .06f, paint);
            canvas.drawLine(.43f, .43f, .43f, .74f, paint); canvas.drawLine(.57f, .43f, .57f, .74f, paint);
            canvas.restoreToCount(saved);
        }
        @Override public void onLayoutChange(View view, int l, int t, int r, int b, int ol, int ot, int or, int ob) { ViewGroup root = row.get(); if (shown && root != null) { setBounds(0, 0, root.getWidth(), root.getHeight()); invalidateSelf(); } }
        @Override public void onViewAttachedToWindow(View view) { refresh(); }
        @Override public void onViewDetachedFromWindow(View view) { refresh(); }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
