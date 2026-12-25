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
import java.util.Map;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import java.util.concurrent.atomic.AtomicReference;
import static com.nice.mm.core.feature.AntiRecallSettings.*;
/** One row overlay per retained message. Neither decoration changes the row or the message payload. */
public final class RecallBadge implements DeferredCleanup {
    private final FeatureContext context;
    private final FeatureUi ui;
    private final RecallRecords records;
    private final WeakHashMap<ViewGroup, Binding> rows = new WeakHashMap<>();
    private static final AtomicReference<RecallBadge> CURRENT = new AtomicReference<>();
    private record Style(boolean marker, boolean dynamic, int effect, String colors, int period, int width) { }
    private volatile Style requested;
    private Style style;
    private RecallMotion motion;
    private boolean motionFailed;
    private boolean pending;
    private long bindOrder;
    private volatile boolean closed;
    // Until the first valid binding, install rollback has no main-thread debt.
    private volatile boolean detached = true;
    private boolean cleanupPending;
    public RecallBadge(FeatureContext context, FeatureUi ui, RecallRecords records) throws Exception {
        this.context = context; this.ui = ui; this.records = records;
        requested = style = new Style(context.setting(NOTICE_MARKER), context.setting(DYNAMIC),
                context.setting(STYLE), context.setting(COLORS), context.setting(PERIOD), context.setting(WIDTH));
        context.<String, Object>cache(this).put("recall-visual-state", this, MOTION_BYTES);
        context.own(this);
        CURRENT.set(this);
    }
    /** Called after registry admission. Only the current process owner receives hot visual edits. */
    public static void configure(Map<String, Object> values) {
        RecallBadge owner = CURRENT.get();
        if (owner == null || owner.closed || !owner.context.isActive() || !visual(values)) return;
        Style next = new Style((Boolean) values.get(NOTICE_MARKER.id()), (Boolean) values.get(DYNAMIC.id()),
                (Integer) values.get(STYLE.id()), (String) values.get(COLORS.id()),
                (Integer) values.get(PERIOD.id()), (Integer) values.get(WIDTH.id()));
        if (next.equals(owner.requested)) return;
        owner.requested = next;
        owner.requestRefresh();
    }
    // This private FeatureUi only runs this drain. Coalesce incoming records and palette changes.
    public synchronized void requestRefresh() {
        if (pending || closed || !context.isActive()) return;
        pending = true;
        if (!ui.post(this::refresh)) pending = false;
    }
    @FunctionalInterface public interface ContentSelector { View select(Object holder, ViewGroup row) throws Exception; }
    public void bind(ViewGroup row, Object holder, ContentSelector selector, String talker, long id, long serverId, boolean outgoing) {
        if (closed || !context.isActive()) return;
        if (holder == null || talker == null || talker.isBlank() || talker.length() > 256) {
            clear(row);
            return;
        }
        if (detached) synchronized (this) {
            if (closed) return;
            detached = false;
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
        synchronized (this) { pending = false; }
        if (closed || !context.isActive()) return;
        Style next = requested;
        if (next != style) {
            style = next;
            motionFailed = false;
            motion = null;
        }
        for (Binding binding : rows.values()) binding.refresh();
    }
    @Override public boolean cleanupComplete() { return detached; }
    @Override public void close() {
        synchronized (this) {
            closed = true;
            CURRENT.compareAndSet(this, null);
            if (detached || cleanupPending) return;
            cleanupPending = true;
        }
        boolean async = android.os.Looper.myLooper() != android.os.Looper.getMainLooper();
        ui.cleanup(() -> {
            motion = null;
            boolean complete = true;
            for (var iterator = rows.values().iterator(); iterator.hasNext();) {
                Binding binding = iterator.next();
                try {
                    binding.close();
                    iterator.remove();
                } catch (RuntimeException failure) {
                    complete = false;
                    context.reportCleanup(failure);
                }
            }
            synchronized (this) {
                detached = complete;
                cleanupPending = false;
            }
            // Reap the retained handle and visual cache only after UI has really detached.
            if (async && complete) {
                try { context.requestCleanup(); }
                catch (RuntimeException failure) { context.reportCleanup(failure); }
            }
        });
    }
    private final class Binding extends Drawable implements View.OnLayoutChangeListener, View.OnAttachStateChangeListener, Runnable {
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
        boolean shown, closed, watching, faded, posted;
        RecallMotion.Track track;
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
                selected.addOnLayoutChangeListener(this); root.getOverlay().add(this); shown = true;
            }
            if (shown && root != null && selected != null) {
                if (style.marker && !faded) {
                    originalAlpha = selected.getAlpha();
                    selected.setAlpha(originalAlpha * .5f);
                    faded = true;
                } else if (!style.marker) restoreAlpha(selected);
                if (!style.dynamic || motionFailed) stop(root);
                setBounds(0, 0, root.getWidth(), root.getHeight());
                invalidateSelf();
            }
        }
        private void restoreAlpha(View target) {
            if (faded && target != null && target.getAlpha() == originalAlpha * .5f) target.setAlpha(originalAlpha);
            faded = false;
        }
        private void stop(ViewGroup root) {
            if (posted && root != null) root.removeCallbacks(this);
            posted = false;
            track = null;
        }
        // Request a single invalidation. Only a subsequent real draw can schedule another frame.
        @Override public void run() {
            if (!posted) return;
            posted = false;
            ViewGroup root = row.get();
            if (shown && !closed && !RecallBadge.this.closed && style.dynamic && context.isActive()
                    && root != null && root.isAttachedToWindow()) invalidateSelf();
        }
        void hide(ViewGroup root, View target) {
            stop(root);
            restoreAlpha(target);
            if (target != null) target.removeOnLayoutChangeListener(this);
            if (root != null) root.getOverlay().remove(this);
            shown = false;
            content.clear();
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
            if (!shown || closed || RecallBadge.this.closed || !context.isActive() || root == null || target == null
                    || !root.isAttachedToWindow() || !target.isAttachedToWindow() || !root.isShown() || !target.isShown()
                    || root.getWindowVisibility() != View.VISIBLE) return;
            float density = root.getResources().getDisplayMetrics().density;
            float size = Math.min(18 * density, Math.min(root.getWidth(), target.getHeight()));
            if (size <= 0) return;
            if (rowPosition == null) {
                rowPosition = new int[2];
                contentPosition = new int[2];
            }
            root.getLocationOnScreen(rowPosition); target.getLocationOnScreen(contentPosition);
            float left = contentPosition[0] - rowPosition[0];
            if (style.dynamic && !motionFailed) {
                try {
                    if (motion == null) motion = new RecallMotion(style.effect, style.colors, style.period, style.width);
                    if (track == null) track = new RecallMotion.Track();
                    boolean drawn = motion.draw(canvas, track, target.getWidth(), target.getHeight(), density,
                            left, contentPosition[1] - rowPosition[1]);
                    if (drawn && !posted) {
                        posted = true;
                        root.postOnAnimation(this);
                    }
                } catch (RuntimeException failure) {
                    motionFailed = true;
                    motion = null;
                    stop(root);
                    context.report(failure);
                }
            }
            if (!style.marker) return;
            Paint paint = paint();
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
        @Override public void onViewDetachedFromWindow(View view) {
            // Android can still report attached inside the detach callback.
            if (shown) hide(row.get(), content.get());
            if (watching) view.removeOnLayoutChangeListener(this);
            watching = false;
        }
        @Override public void setAlpha(int alpha) { paint().setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint().setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
