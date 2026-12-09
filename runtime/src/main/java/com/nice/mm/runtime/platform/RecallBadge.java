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
import java.util.WeakHashMap;
/** Up to 64 owned bindings with weak views; no animation, polling, root alpha changes or message mutation. */
public final class RecallBadge implements AutoCloseable {
    private final FeatureContext context;
    private final FeatureUi ui;
    private final RecallRecords records;
    private final WeakHashMap<ViewGroup, Binding> rows = new WeakHashMap<>();
    private long bindOrder;
    private volatile boolean closed;
    public RecallBadge(FeatureContext context, FeatureUi ui, RecallRecords records) throws Exception {
        this.context = context; this.ui = ui; this.records = records; context.own(this);
    }
    @FunctionalInterface public interface ContentSelector { View select(Object holder, ViewGroup row) throws Exception; }
    public void bind(ViewGroup row, Object holder, ContentSelector selector, String talker, long id, long serverId, boolean outgoing) {
        if (closed || !context.isActive()) return;
        if (holder == null || talker == null || talker.isBlank() || talker.length() > 256) {
            clear(row);
            return;
        }
        Binding binding = rows.get(row);
        if (binding == null) {
            if (rows.size() >= 64) {
                ViewGroup oldest = null;
                long order = Long.MAX_VALUE;
                for (var entry : rows.entrySet()) {
                    if (entry.getValue().lastBind < order) {
                        oldest = entry.getKey();
                        order = entry.getValue().lastBind;
                    }
                }
                if (oldest != null) clear(oldest);
            }
            binding = new Binding(row);
            rows.put(row, binding);
        }
        binding.bind(holder, selector, talker, id, serverId, outgoing);
        binding.refresh(); // Even an unmarked row must be discoverable by a later live recall.
    }
    public void clear(ViewGroup row) {
        Binding binding = rows.get(row);
        if (binding != null) {
            binding.close();
            rows.remove(row);
        }
    }
    public void refresh() {
        if (closed || !context.isActive()) return;
        for (Binding binding : rows.values()) binding.refresh();
    }
    @Override public void close() {
        closed = true;
        ui.cleanup(() -> {
            for (Binding binding : rows.values()) binding.close();
            rows.clear();
        });
    }
    private final class Binding extends Drawable implements View.OnLayoutChangeListener, View.OnAttachStateChangeListener {
        final WeakReference<ViewGroup> row;
        WeakReference<View> content = new WeakReference<>(null);
        WeakReference<Object> holder = new WeakReference<>(null);
        ContentSelector selector;
        String talker;
        long id, serverId, lastBind;
        boolean outgoing;
        Paint paint;
        int[] rowPosition, contentPosition;
        float originalAlpha;
        boolean shown, closed, watching;
        Binding(ViewGroup row) {
            this.row = new WeakReference<>(row);
            row.addOnAttachStateChangeListener(this);
        }
        void bind(Object holder, ContentSelector selector, String talker, long id, long serverId, boolean outgoing) {
            Object previousHolder = this.holder.get();
            if (lastBind != 0 && previousHolder == holder && this.id == id && this.serverId == serverId
                    && this.outgoing == outgoing && this.talker.equals(talker)) return;
            if (shown) hide(row.get(), content.get());
            if (previousHolder != holder) this.holder = new WeakReference<>(holder);
            this.selector = selector;
            this.talker = talker;
            this.id = id;
            this.serverId = serverId;
            this.outgoing = outgoing;
            lastBind = ++bindOrder;
        }
        private Paint paint() {
            if (paint == null) {
                paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                paint.setColor(Color.rgb(229, 57, 53));
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
            }
            return paint;
        }
        void refresh() {
            ViewGroup root = row.get();
            boolean recalled = !closed && !RecallBadge.this.closed && context.isActive() && root != null &&
                    root.isAttachedToWindow() && records.contains(talker, id, serverId);
            if (root != null && recalled != watching) {
                if (recalled) root.addOnLayoutChangeListener(this);
                else root.removeOnLayoutChangeListener(this);
                watching = recalled;
            }
            View selected = null;
            if (recalled) {
                try { selected = selector.select(holder.get(), root); }
                catch (Exception failure) { context.report(failure); }
            }
            View previous = content.get();
            if (shown && (selected != previous || !recalled)) hide(root, previous);
            if (recalled && selected != null && !shown) {
                content = new WeakReference<>(selected);
                originalAlpha = selected.getAlpha(); selected.setAlpha(originalAlpha * .5f);
                selected.addOnLayoutChangeListener(this); root.getOverlay().add(this); shown = true;
            }
            if (shown && root != null) { setBounds(0, 0, root.getWidth(), root.getHeight()); invalidateSelf(); }
        }
        void hide(ViewGroup root, View target) {
            if (target != null) {
                if (target.getAlpha() == originalAlpha * .5f) target.setAlpha(originalAlpha);
                target.removeOnLayoutChangeListener(this);
            }
            if (root != null) root.getOverlay().remove(this);
            shown = false;
        }
        void close() {
            if (closed) return;
            ViewGroup root = row.get();
            if (shown) hide(root, content.get());
            if (root != null) { root.removeOnAttachStateChangeListener(this); root.removeOnLayoutChangeListener(this); }
            watching = false;
            closed = true;
        }
        @Override public void draw(Canvas canvas) {
            ViewGroup root = row.get(); View target = content.get();
            if (!shown || closed || !context.isActive() || root == null || target == null || !root.isShown() || !target.isShown()) return;
            float density = root.getResources().getDisplayMetrics().density;
            float size = Math.min(18 * density, Math.min(root.getWidth(), target.getHeight()));
            if (size <= 0) return;
            if (rowPosition == null) {
                rowPosition = new int[2];
                contentPosition = new int[2];
            }
            Paint paint = paint();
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
        @Override public void onLayoutChange(View view, int l, int t, int r, int b, int ol, int ot, int or, int ob) { refresh(); }
        @Override public void onViewAttachedToWindow(View view) { refresh(); }
        @Override public void onViewDetachedFromWindow(View view) { refresh(); }
        @Override public void setAlpha(int alpha) { paint().setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint().setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
