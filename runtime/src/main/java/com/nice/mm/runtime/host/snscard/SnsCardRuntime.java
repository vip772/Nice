package com.nice.mm.runtime.host.snscard;

import android.app.Activity;
import android.app.Application;
import android.graphics.Outline;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.SnsCardSettings;
import com.nice.mm.core.lifecycle.BudgetCache;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.KeyedCallbacks;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.host.monet.MonetUiTheme;
import com.nice.mm.runtime.platform.FeatureUi;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import com.nice.mm.runtime.platform.ListCardVisuals;
import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.List;
import java.util.WeakHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;
import java.util.concurrent.atomic.AtomicBoolean;

/** Native timeline rows, joined by adjacent author identity without merging models or events. */
public final class SnsCardRuntime implements DeferredCleanup, BooleanSupplier {
    private static final int ROW_TAG = 0x7e0f4e65, LIST_TAG = 0x7e0f4e66;
    private static final ResourceBudget UPDATE_BUDGET = new ResourceBudget(1, 1, 1);
    private static final ResourceBudget CLEANUP_BUDGET = new ResourceBudget(1, 1, 1);
    private final FeatureContext context;
    private final SnsCardSource source;
    private final Handler main = new Handler(Looper.getMainLooper());
    // All view indexes belong to main. Values never strongly reference their weak keys.
    private final WeakHashMap<View, Boolean> rows = new WeakHashMap<>();
    private final WeakHashMap<ViewGroup, Boolean> lists = new WeakHashMap<>();
    private final WeakHashMap<ListCardVisuals.Shadow, Boolean> shadows = new WeakHashMap<>();
    private final WeakReference<HostRecoverySignals> cleanupToken = HostRecoverySignals.uiCleanupToken();
    private final KeyedCallbacks updates, cleanup;
    private final Runnable replay = this::replayVisible;
    private final AtomicBoolean discoveryPending = new AtomicBoolean();
    private volatile boolean stopped, restored;

    private SnsCardRuntime(FeatureContext context, Application application) throws Exception {
        this.context = context;
        source = new SnsCardSource(application.getClassLoader());
        KeyedCallbacks.Dispatcher dispatcher = new KeyedCallbacks.Dispatcher() {
            @Override public boolean enqueue(Runnable work, long delay) { return main.postDelayed(work, delay); }
            @Override public void remove(Runnable work) { main.removeCallbacks(work); }
        };
        updates = new KeyedCallbacks(dispatcher, UPDATE_BUDGET, SnsCardSettings.ID, 1, this, this::fail);
        cleanup = new KeyedCallbacks(new KeyedCallbacks.Dispatcher() {
            @Override public boolean enqueue(Runnable work, long delay) {
                return main.postDelayed(() -> {
                    work.run();
                    if (restored) HostRecoverySignals.uiCleanupCompleted(cleanupToken);
                }, delay);
            }
            @Override public void remove(Runnable work) { }
        }, CLEANUP_BUDGET, SnsCardSettings.ID, 1, () -> true, context::reportCleanup);
    }

    public static void install(FeatureContext context, Application application) throws Exception {
        SnsCardRuntime owner = new SnsCardRuntime(context, application);
        context.own(owner);
        BudgetCache<String, Boolean> reservation = context.cache(owner);
        reservation.put("ui-state", Boolean.TRUE, SnsCardSettings.STATE_BYTES);
        owner.start();
    }
    @Override public boolean getAsBoolean() { return !stopped && context.isActive(); }
    private void start() throws Exception {
        context.modify(source.bind, call -> {
            Object result = call.proceed(); // Exactly once; original result/exception and arguments preserved.
            if (getAsBoolean() && Looper.myLooper() == Looper.getMainLooper()) {
                try {
                    Object holder = call.argument(0), adapter = source.adapter(call.receiver());
                    ViewGroup list = source.list(holder);
                    if (list != null && source.isList(list) && trackList(list, adapter)
                            && decorate(source.row(holder), list, source.rows(adapter),
                                    ((Number) call.argument(2)).intValue(), call.argument(1)))
                        scheduleReplay(false);
                } catch (Exception failure) { fail(failure); }
            }
            return result;
        });
        context.modify(source.recycle, call -> {
            Object result = call.proceed();
            if (getAsBoolean() && Looper.myLooper() == Looper.getMainLooper()) {
                try { releaseRow(source.row(call.argument(0))); }
                catch (Exception failure) { fail(failure); }
            }
            return result;
        });
        // q is shared with anti-recall's success observer. It only signals owned, coalesced work;
        // no host mutation or native rebind/notify is performed inside a read-only observation.
        context.after(source.committed, call -> scheduleReplay(false));
        FeatureUi.observeResumes(context, call -> {
            if (call.receiver() instanceof Activity activity && timeline(activity)) scheduleReplay(true);
        });
        scheduleReplay(true);
    }
    private static boolean timeline(Activity activity) {
        String name = activity.getClass().getName();
        return name.equals("com.tencent.mm.plugin.sns.ui.improve.ImproveSnsTimelineUI")
                || name.equals("com.tencent.mm.plugin.sns.ui.SnsTimeLineUI");
    }
    private void fail(Throwable failure) { context.report(failure); context.abortInstallation(); }
    private void scheduleReplay(boolean discover) {
        if (discover) discoveryPending.set(true);
        if (getAsBoolean() && !updates.post("visible", 0, replay))
            throw new RejectedExecutionException("Moments card replay capacity");
    }
    private void replayVisible() {
        if (!getAsBoolean()) return;
        try {
            if (discoveryPending.getAndSet(false)) {
                Activity activity = HostRecoverySignals.resumedActivity();
                if (activity != null && timeline(activity) && !activity.isDestroyed() && !activity.isFinishing())
                    visit(activity.getWindow().getDecorView(), new int[]{1024}, 0);
            }
            // Also covers a still-attached list while an input dialog owns resumed activity.
            for (ViewGroup list : lists.keySet()) {
                if (!list.isAttachedToWindow()) continue;
                if (decorateVisible(list)) scheduleRetryAfterLayout(list);
            }
        } catch (Exception failure) { fail(failure); }
    }
    private void scheduleRetryAfterLayout(ViewGroup list) {
        Object tag = list.getTag(LIST_TAG);
        if (tag instanceof ListState state && state.owner.get() == this) state.retryBeforeNextDraw(list);
    }
    private void visit(View view, int[] remaining, int depth) throws Exception {
        if (depth > 32 || --remaining[0] < 0 || !getAsBoolean()) return;
        if (source.isList(view)) {
            ViewGroup list = (ViewGroup) view;
            trackList(list, source.listAdapter(list));
            return;
        }
        if (view instanceof android.widget.AbsListView) return;
        if (view instanceof ViewGroup group) {
            // Never descend into native feed rows or unrelated RecyclerViews.
            if (source.isRecycler(group)) return;
            for (int i = 0; i < group.getChildCount() && remaining[0] > 0; i++)
                visit(group.getChildAt(i), remaining, depth + 1);
        }
    }
    private boolean trackList(ViewGroup list, Object adapter) {
        if (!source.isAdapter(adapter)) return false;
        Object tag = list.getTag(LIST_TAG);
        if (tag instanceof ListState state && state.owner.get() == this) {
            if (state.adapter.get() != adapter) state.adapter = new WeakReference<>(adapter);
            return true;
        }
        if (tag != null) throw new IllegalStateException("Moments card list ownership");
        Iterator<ViewGroup> old = lists.keySet().iterator();
        while (old.hasNext()) {
            ViewGroup previous = old.next();
            if (!previous.isAttachedToWindow()) { releaseList(previous); old.remove(); }
        }
        if (lists.size() >= SnsCardSettings.MAX_LISTS) throw new RejectedExecutionException("Moments card list capacity");
        ListState state = new ListState(this, adapter);
        lists.put(list, Boolean.TRUE);
        list.setTag(LIST_TAG, state);
        list.addOnAttachStateChangeListener(state);
        list.addOnLayoutChangeListener(state);
        return true;
    }
    private boolean decorateVisible(ViewGroup list) throws Exception {
        if (!(list.getTag(LIST_TAG) instanceof ListState state) || state.owner.get() != this) return false;
        Object adapter = state.adapter.get();
        if (adapter == null || source.listAdapter(list) != adapter) return false;
        List<?> data = source.rows(adapter);
        if (list.getChildCount() > SnsCardSettings.MAX_ROWS) throw new RejectedExecutionException("Moments visible row capacity");
        boolean retry = false;
        for (int i = 0; getAsBoolean() && i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            Object holder = source.holder(list, row);
            if (holder != null) retry |= decorate(row, list, data, source.position(holder, adapter), source.item(holder));
        }
        return retry;
    }
    private boolean decorate(View row, ViewGroup list, List<?> data, int position, Object item) throws Exception {
        if (!getAsBoolean()) return false;
        if (!source.isItem(item)) { releaseRow(row); return false; }
        int edges = source.edges(data, position, item);
        if (edges < 0) {
            if (row.getTag(ROW_TAG) instanceof RowState state && state.owner.get() == this)
                state.suspend(row);
            return true; // A valid row item may not yet have a stable adapter identity/position.
        }
        if (row.getTag(ROW_TAG) instanceof RowState state && state.owner.get() == this) {
            state.apply(row, list, edges);
            return false;
        }
        if (rows.size() >= SnsCardSettings.MAX_ROWS) throw new RejectedExecutionException("Moments card row capacity");
        if (shadows.size() >= SnsCardSettings.MAX_ROWS) {
            Iterator<ListCardVisuals.Shadow> expired = shadows.keySet().iterator();
            while (expired.hasNext()) {
                ListCardVisuals.Shadow shadow = expired.next();
                if (shadow.rowGone()) { shadow.close(); expired.remove(); }
            }
        }
        if (shadows.size() >= SnsCardSettings.MAX_ROWS) throw new RejectedExecutionException("Moments card shadow capacity");
        if (row.getTag(ROW_TAG) != null) throw new IllegalStateException("Moments card row ownership");
        RowState state = new RowState(this, row);
        rows.put(row, Boolean.TRUE);
        shadows.put(state.shadow, Boolean.TRUE);
        row.setTag(ROW_TAG, state); // Record restoration before any fallible visual write.
        state.install(row, list, edges);
        return false;
    }
    private void releaseRow(View row) {
        if (row.getTag(ROW_TAG) instanceof RowState state && state.owner.get() == this) {
            state.restore(row);
            shadows.remove(state.shadow);
            rows.remove(row);
        }
    }
    private void releaseList(ViewGroup list) {
        if (list.getTag(LIST_TAG) instanceof ListState state && state.owner.get() == this) {
            state.cancelRetry();
            list.removeOnAttachStateChangeListener(state);
            list.removeOnLayoutChangeListener(state);
            list.setTag(LIST_TAG, null);
        }
    }
    private void restore() {
        RuntimeException failure = null;
        Iterator<View> rowIterator = rows.keySet().iterator();
        while (rowIterator.hasNext()) {
            try {
                View row = rowIterator.next();
                if (row.getTag(ROW_TAG) instanceof RowState state && state.owner.get() == this) state.restore(row);
                rowIterator.remove();
            } catch (RuntimeException error) { failure = accumulate(failure, error); }
        }
        Iterator<ViewGroup> listIterator = lists.keySet().iterator();
        while (listIterator.hasNext()) {
            try { releaseList(listIterator.next()); listIterator.remove(); }
            catch (RuntimeException error) { failure = accumulate(failure, error); }
        }
        Iterator<ListCardVisuals.Shadow> shadowIterator = shadows.keySet().iterator();
        while (shadowIterator.hasNext()) {
            try { shadowIterator.next().close(); shadowIterator.remove(); }
            catch (RuntimeException error) { failure = accumulate(failure, error); }
        }
        restored = rows.isEmpty() && lists.isEmpty() && shadows.isEmpty();
        if (failure != null) throw failure;
    }
    private static RuntimeException accumulate(RuntimeException first, RuntimeException next) {
        if (first == null) return next;
        first.addSuppressed(next);
        return first;
    }
    @Override public void close() {
        stopped = true;
        updates.close();
        if (restored) return;
        if (Looper.myLooper() == Looper.getMainLooper()) restore();
        else if (!cleanup.post("restore", 0, this::restore)) throw new RejectedExecutionException("Moments card cleanup capacity");
    }
    @Override public boolean cleanupComplete() {
        return stopped && restored && updates.outstandingCount() == 0 && cleanup.outstandingCount() == 0;
    }
    private static final class ListState implements View.OnAttachStateChangeListener, View.OnLayoutChangeListener {
        final WeakReference<SnsCardRuntime> owner;
        WeakReference<Object> adapter;
        ViewTreeObserver retryObserver;
        ViewTreeObserver.OnPreDrawListener retryListener;
        ListState(SnsCardRuntime owner, Object adapter) { this.owner = new WeakReference<>(owner); this.adapter = new WeakReference<>(adapter); }
        void retryBeforeNextDraw(ViewGroup list) {
            if (retryListener != null || !list.isAttachedToWindow()) return;
            ViewTreeObserver observer = list.getViewTreeObserver();
            if (!observer.isAlive()) return;
            ViewTreeObserver.OnPreDrawListener listener = new ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    if (retryListener != this) return true;
                    SnsCardRuntime runtime = owner.get();
                    try {
                        cancelRetry();
                        // Exactly one post-layout retry. If the host is still in a transient
                        // state, its next bind/commit/attach/layout event owns the next attempt.
                        if (runtime != null && runtime.getAsBoolean() && list.isAttachedToWindow())
                            runtime.decorateVisible(list);
                    } catch (Exception failure) {
                        if (runtime != null) runtime.fail(failure);
                    }
                    return true;
                }
            };
            retryObserver = observer;
            retryListener = listener;
            observer.addOnPreDrawListener(listener);
        }
        void cancelRetry() {
            ViewTreeObserver observer = retryObserver;
            ViewTreeObserver.OnPreDrawListener listener = retryListener;
            if (observer != null && listener != null && observer.isAlive()) observer.removeOnPreDrawListener(listener);
            retryObserver = null;
            retryListener = null;
        }
        @Override public void onViewAttachedToWindow(View view) {
            SnsCardRuntime runtime = owner.get();
            if (runtime != null && runtime.getAsBoolean()) {
                try {
                    if (runtime.decorateVisible((ViewGroup) view)) runtime.scheduleReplay(false);
                } catch (Exception failure) { runtime.fail(failure); }
            }
        }
        @Override public void onViewDetachedFromWindow(View view) {
            SnsCardRuntime runtime = owner.get();
            try { cancelRetry(); }
            catch (RuntimeException failure) { if (runtime != null) runtime.fail(failure); }
        }
        @Override public void onLayoutChange(View view, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
            if (r - l != or - ol || b - t != ob - ot) onViewAttachedToWindow(view);
        }
    }
    private static final class RowState extends ViewOutlineProvider implements View.OnLayoutChangeListener, View.OnAttachStateChangeListener {
        final WeakReference<SnsCardRuntime> owner;
        final ViewOutlineProvider originalOutline;
        final boolean originalClip;
        final ListCardVisuals.Border border = new ListCardVisuals.Border();
        final ListCardVisuals.Shadow shadow;
        int edges = -1, mode, horizontal, vertical;
        float density, radius;
        boolean visualsInstalled;
        MonetUiTheme.Snapshot palette;
        RowState(SnsCardRuntime owner, View row) {
            this.owner = new WeakReference<>(owner);
            originalOutline = row.getOutlineProvider(); originalClip = row.getClipToOutline();
            shadow = new ListCardVisuals.Shadow(this.owner, row, 2);
        }
        void install(View row, ViewGroup list, int edges) {
            row.addOnLayoutChangeListener(this);
            row.addOnAttachStateChangeListener(this);
            apply(row, list, edges);
        }
        void apply(View row, ViewGroup list, int nextEdges) {
            SnsCardRuntime runtime = owner.get();
            if (runtime == null || !runtime.getAsBoolean()) return;
            float nextDensity = row.getResources().getDisplayMetrics().density;
            int nextMode = row.getResources().getConfiguration().uiMode;
            MonetUiTheme.Snapshot nextPalette = MonetUiTheme.snapshot();
            if (density != nextDensity || mode != nextMode || palette != nextPalette || edges != nextEdges) {
                density = nextDensity; mode = nextMode; palette = nextPalette; edges = nextEdges;
                horizontal = Math.round(8 * density); vertical = Math.round(4 * density); radius = 24 * density;
                boolean dark = (mode & 0x30) == 0x20;
                // Dark mode needs the existing edge-only light gradient: the native row
                // background remains untouched and the exterior black shadow has little contrast.
                border.configure(horizontal, vertical, radius, density,
                        MonetUiTheme.color(row.getContext(), MonetPalette.Role.DIVIDER, dark ? 0x38ffffff : 0x22000000), dark, dark, edges);
                row.invalidateOutline();
            }
            if (!visualsInstalled) {
                row.getOverlay().add(border);
                visualsInstalled = true;
                shadow.setAlpha(255);
            }
            if (row.getOutlineProvider() != this) { row.setOutlineProvider(this); row.invalidateOutline(); }
            if (!row.getClipToOutline()) row.setClipToOutline(true);
            size(row); shadow.attach(list);
        }
        void suspend(View row) {
            if (!visualsInstalled) return;
            shadow.setAlpha(0);
            row.getOverlay().remove(border);
            visualsInstalled = false;
            if (row.getOutlineProvider() == this) {
                row.setOutlineProvider(originalOutline);
                if (row.getClipToOutline()) row.setClipToOutline(originalClip);
                row.invalidateOutline();
            }
        }
        void size(View row) {
            Rect bounds = border.getBounds();
            if (bounds.right != row.getWidth() || bounds.bottom != row.getHeight()) {
                border.setBounds(0, 0, row.getWidth(), row.getHeight()); row.invalidateOutline();
            }
            shadow.geometry(row.getWidth(), row.getHeight(), horizontal, vertical, radius, density, edges);
        }
        @Override public void getOutline(View row, Outline outline) {
            int x = Math.min(horizontal, row.getWidth() / 4), y = Math.min(vertical, row.getHeight() / 4);
            float rounded = Math.min(radius, (row.getHeight() - 2 * y) / 2f);
            outline.setRoundRect(x, (edges & ListCardVisuals.FIRST) != 0 ? y : -Math.round(rounded),
                    row.getWidth() - x, (edges & ListCardVisuals.LAST) != 0 ? row.getHeight() - y : row.getHeight() + Math.round(rounded), rounded);
            outline.setAlpha(0f);
        }
        @Override public void onLayoutChange(View row, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
            SnsCardRuntime runtime = owner.get();
            if (runtime == null || !runtime.getAsBoolean()) return;
            boolean sizeChanged = r - l != or - ol || b - t != ob - ot;
            boolean boundsChanged = l != ol || t != ot || r != or || b != ob;
            if (sizeChanged) size(row);
            if (!visualsInstalled && boundsChanged) onViewAttachedToWindow(row);
        }
        @Override public void onViewAttachedToWindow(View row) {
            SnsCardRuntime runtime = owner.get();
            if (runtime == null || !runtime.getAsBoolean() || !(row.getParent() instanceof ViewGroup list)) return;
            try {
                if (list.getTag(LIST_TAG) instanceof ListState state && state.owner.get() == runtime) {
                    Object adapter = state.adapter.get(), holder = runtime.source.holder(list, row);
                    if (adapter != null && holder != null
                            && runtime.decorate(row, list, runtime.source.rows(adapter),
                                    runtime.source.position(holder, adapter), runtime.source.item(holder)))
                        runtime.scheduleReplay(false);
                }
            } catch (Exception failure) { runtime.fail(failure); }
        }
        @Override public void onViewDetachedFromWindow(View row) { }
        void restore(View row) {
            shadow.close();
            row.removeOnLayoutChangeListener(this);
            row.removeOnAttachStateChangeListener(this);
            row.getOverlay().remove(border);
            visualsInstalled = false;
            if (row.getOutlineProvider() == this) { row.setOutlineProvider(originalOutline); if (row.getClipToOutline()) row.setClipToOutline(originalClip); }
            if (row.getTag(ROW_TAG) == this) row.setTag(ROW_TAG, null);
        }
    }
}
