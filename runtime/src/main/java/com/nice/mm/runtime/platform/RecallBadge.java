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
/** Up to 64 owned bindings with weak views; no animation, polling, root alpha changes or message mutation. */
public final class RecallBadge implements AutoCloseable {
    private final FeatureContext context;
    private final FeatureUi ui;
    private final RecallRecords records;
    private final ArrayList<Binding> rows = new ArrayList<>();
    private volatile boolean closed;
    public RecallBadge(FeatureContext context, FeatureUi ui, RecallRecords records) throws Exception {
        this.context = context; this.ui = ui; this.records = records; context.own(this);
    }
    public void bind(ViewGroup row, View content, String talker, long id, long serverId, boolean outgoing) {
        for (int i = rows.size() - 1; i >= 0; i--) {
            Binding existing = rows.get(i);
            if (existing.closed || existing.row.get() == null) { existing.close(); rows.remove(i); continue; }
            if (existing.row.get() != row) continue;
            if (existing.content.get() == content && existing.id == id && existing.serverId == serverId &&
                    existing.outgoing == outgoing && existing.talker.equals(talker)) { existing.refresh(); return; }
            existing.close(); rows.remove(i);
        }
        if (closed || !context.isActive() || content == null || content == row ||
                talker == null || talker.isBlank() || talker.length() > 256) return;
        if (rows.size() >= 64) rows.remove(0).close();
        Binding binding = new Binding(row, content, talker, id, serverId, outgoing);
        rows.add(binding); binding.refresh();
    }
    public void clear(ViewGroup row) {
        for (int i = rows.size() - 1; i >= 0; i--) {
            Binding binding = rows.get(i);
            if (binding.row.get() == row || binding.closed || binding.row.get() == null) {
                binding.close(); rows.remove(i);
            }
        }
    }
    public void refresh() {
        if (closed || !context.isActive()) return;
        for (Binding binding : rows) binding.refresh();
    }
    @Override public void close() {
        closed = true;
        ui.cleanup(() -> {
            for (Binding binding : rows) binding.close();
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
            row.addOnAttachStateChangeListener(this);
        }
        void refresh() {
            ViewGroup root = row.get(); View target = content.get();
            boolean next = !closed && !RecallBadge.this.closed && context.isActive() && root != null && target != null &&
                    root.isAttachedToWindow() && records.contains(talker, id, serverId);
            if (next != shown && root != null && target != null) {
                if (next) {
                    originalAlpha = target.getAlpha(); target.setAlpha(originalAlpha * .5f);
                    root.addOnLayoutChangeListener(this); target.addOnLayoutChangeListener(this); root.getOverlay().add(this);
                } else {
                    target.setAlpha(originalAlpha); root.removeOnLayoutChangeListener(this);
                    target.removeOnLayoutChangeListener(this); root.getOverlay().remove(this);
                }
                shown = next;
            }
            if (shown && root != null) { setBounds(0, 0, root.getWidth(), root.getHeight()); invalidateSelf(); }
        }
        void close() {
            if (closed) return;
            closed = true; refresh(); ViewGroup root = row.get();
            if (root != null) { root.removeOnAttachStateChangeListener(this); root.removeOnLayoutChangeListener(this); root.getOverlay().remove(this); }
            View target = content.get();
            if (target != null) {
                if (shown) target.setAlpha(originalAlpha);
                target.removeOnLayoutChangeListener(this);
            }
            shown = false;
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
