package com.nice.mm.runtime.host.homecapsule;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Outline;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ListView;
import android.widget.ListAdapter;
import android.widget.HeaderViewListAdapter;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.HomeCapsuleSettings;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.lifecycle.BudgetCache;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.KeyedCallbacks;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.host.monet.MonetUiTheme;
import com.nice.mm.runtime.platform.ListCardVisuals.Border;
import com.nice.mm.runtime.platform.ListCardVisuals.Highlight;
import com.nice.mm.runtime.platform.ListCardVisuals.Shadow;
import com.nice.mm.runtime.platform.FeatureUi;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.Iterator;
import java.util.WeakHashMap;
import java.util.concurrent.RejectedExecutionException;

/**
 * Decorates native conversation rows, never a replacement list or wrapper. Background,
 * foreground, content, geometry, native tags and touch handlers stay with their owners.
 * The outline only clips content; list overlays draw exterior shadows and row overlays draw glass rims
 * without changing native Z, filtering content or taking background ownership from Monet/immersive.
 * No bitmap, software layer, draw hook, animation or per-frame traversal is used.
 */
public final class HomeCapsuleRuntime implements DeferredCleanup, java.util.function.BooleanSupplier {
    private static final int ROW_TAG = 0x7e0f4e63;
    private static final int LIST_TAG = 0x7e0f4e64;
    private static final String LIST = "com.tencent.mm.ui.conversation.ConversationListView";
    private static final String LAUNCHER = "com.tencent.mm.ui.LauncherUI";
    private static final ResourceBudget UPDATE_BUDGET = new ResourceBudget(1, 1, 1);
    private static final ResourceBudget CLEANUP_BUDGET = new ResourceBudget(1, 1, 1);

    private final FeatureContext context;
    private final Application application;
    private final int shadow;
    private final boolean glass;
    private final boolean card;
    private HomeConversationGroups groups;
    private HomeCapsuleBindings bindings;
    private final Handler main = new Handler(Looper.getMainLooper());
    // A Drawable's callback may reach ViewOverlay -> View. Do not retain RowState in
    // weak-map values: each row owns its state via ROW_TAG; indexes contain scalars.
    private final WeakHashMap<View, Boolean> rows = new WeakHashMap<>();
    private final WeakHashMap<ViewGroup, Boolean> lists = new WeakHashMap<>();
    // Overlay callbacks can reach a list/Activity. Only weak scalar indexes may outlive rows.
    // Count orphan overlays too: row GC alone must not return their capacity.
    private final WeakHashMap<Shadow, Boolean> shadows = new WeakHashMap<>();
    private final WeakReference<HostRecoverySignals> cleanupToken = HostRecoverySignals.uiCleanupToken();
    private final KeyedCallbacks updates;
    private final KeyedCallbacks cleanup;
    private volatile boolean stopped;
    private volatile boolean restored;

    private HomeCapsuleRuntime(FeatureContext context, Application application) {
        this.context = context;
        this.application = application;
        shadow = context.setting(HomeCapsuleSettings.SHADOW);
        glass = context.setting(HomeCapsuleSettings.GLASS);
        card = context.setting(HomeCapsuleSettings.STYLE) == HomeCapsuleSettings.CARD;
        KeyedCallbacks.Dispatcher dispatcher = new KeyedCallbacks.Dispatcher() {
            @Override public boolean enqueue(Runnable work, long delay) { return main.postDelayed(work, delay); }
            @Override public void remove(Runnable work) { main.removeCallbacks(work); }
        };
        updates = new KeyedCallbacks(dispatcher, UPDATE_BUDGET, HomeCapsuleSettings.ID, 1,
                this::active, this::fail);
        KeyedCallbacks.Dispatcher cleanupDispatcher = new KeyedCallbacks.Dispatcher() {
            @Override public boolean enqueue(Runnable work, long delay) {
                return main.postDelayed(() -> {
                    work.run();
                    if (restored) HostRecoverySignals.uiCleanupCompleted(cleanupToken);
                }, delay);
            }
            @Override public void remove(Runnable work) { }
        };
        cleanup = new KeyedCallbacks(cleanupDispatcher, CLEANUP_BUDGET, HomeCapsuleSettings.ID, 1,
                () -> true, context::reportCleanup);
    }

    public static void install(FeatureContext context, Application application) throws Exception {
        context.requireHostCapability(com.nice.mm.core.host.HostCapability.HOME_CAPSULE_LIST);
        HomeCapsuleRuntime owner = new HomeCapsuleRuntime(context, application);
        context.own(owner);
        BudgetCache<String, Boolean> reservation = context.cache(owner);
        reservation.put("ui-state", Boolean.TRUE, HomeCapsuleSettings.STATE_BYTES);
        owner.start();
    }

    @Override public boolean getAsBoolean() { return active(); }
    private boolean active() { return !stopped && context.isActive(); }

    private void start() throws Exception {
        bindings = new HomeCapsuleBindings(application.getClassLoader(), context.hostProfile());
        if (card) groups = new HomeConversationGroups(application.getClassLoader(), context.hostProfile());
        for (Method method : bindings.listBindings) {
            context.modify(method, call -> {
                Object result = call.proceed(); // native receiver, arguments, result and exceptions unchanged
                if (active() && Looper.myLooper() == Looper.getMainLooper()
                        && result instanceof View row && call.argument(2) instanceof ListView list
                        && LIST.equals(list.getClass().getName())) {
                    try {
                        Object adapter = call.receiver();
                        if (card && !groups.supports(adapter)) releaseRow(row);
                        else if (trackList(list)) decorate(row, list, adapter, ((Number) call.argument(0)).intValue());
                    } catch (RuntimeException failure) { fail(failure); }
                }
                return result;
            });
        }
        if (bindings.recyclerBinding != null) context.modify(bindings.recyclerBinding, call -> {
            Object result = call.proceed();
            if (active() && Looper.myLooper() == Looper.getMainLooper()) {
                try {
                    Object holder = call.argument(0);
                    View row = bindings.row(holder);
                    ViewGroup list = bindings.list(holder);
                    Object adapter = bindings.adapter(holder);
                    if (row != null && bindings.recycler(list) && bindings.supportsAdapter(adapter)
                            && (!card || groups.supports(adapter)) && trackList(list))
                        decorate(row, list, adapter, ((Number) call.argument(2)).intValue());
                } catch (ReflectiveOperationException failure) { fail(failure); }
                catch (RuntimeException failure) { fail(failure); }
            }
            return result;
        });
        FeatureUi.observeResumes(context, call -> {
            if (call.receiver() instanceof Activity activity && LAUNCHER.equals(activity.getClass().getName()))
                scheduleReplay();
        });
        scheduleReplay();
    }

    private void fail(Throwable failure) {
        context.report(failure);
        context.abortInstallation();
    }

    private void scheduleReplay() {
        if (active() && !updates.post("visible", 0, this::replay))
            throw new RejectedExecutionException("Homepage capsule replay capacity");
    }

    private void replay() {
        Activity activity = HostRecoverySignals.resumedActivity();
        if (!active() || activity == null || !LAUNCHER.equals(activity.getClass().getName())
                || activity.isFinishing() || activity.isDestroyed()) return;
        int[] remaining = {1024};
        visit(activity.getWindow().getDecorView(), remaining, 0);
    }

    private void visit(View view, int[] remaining, int depth) {
        if (!active() || depth > 32 || --remaining[0] < 0) return;
        if (bindings.recycler(view)) {
            decorateVisible((ViewGroup) view);
            return;
        }
        if (view instanceof ListView list) {
            if (LIST.equals(list.getClass().getName())) decorateVisible(list);
            return; // Never scan message, contact or list-item subtrees.
        }
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount() && remaining[0] > 0; i++)
                visit(group.getChildAt(i), remaining, depth + 1);
    }

    private boolean trackList(ViewGroup list) {
        if (lists.containsKey(list)) return true;
        Context host = list.getContext();
        for (int depth = 0; depth < 8 && host instanceof ContextWrapper wrapper
                && !(host instanceof Activity); depth++) {
            Context next = wrapper.getBaseContext();
            if (next == host) break;
            host = next;
        }
        if (!(host instanceof Activity) || !LAUNCHER.equals(host.getClass().getName())) return false;
        Iterator<ViewGroup> iterator = lists.keySet().iterator();
        while (iterator.hasNext()) {
            ViewGroup old = iterator.next();
            if (!old.isAttachedToWindow()) {
                releaseList(old);
                iterator.remove();
            }
        }
        if (lists.size() >= HomeCapsuleSettings.MAX_LISTS)
            throw new RejectedExecutionException("Homepage capsule list capacity");
        ListState state = new ListState(this);
        lists.put(list, Boolean.TRUE);
        list.setTag(LIST_TAG, state);
        list.addOnAttachStateChangeListener(state);
        return true;
    }

    private void decorateVisible(ViewGroup container) {
        if (bindings.recycler(container)) {
            if (container.getChildCount() > HomeCapsuleSettings.MAX_ROWS)
                throw new RejectedExecutionException("Homepage capsule visible row capacity");
            try {
                Object adapter = bindings.adapter(container);
                if (!bindings.supportsAdapter(adapter) || card && !groups.supports(adapter)) {
                    if (lists.containsKey(container)) for (int i = 0; active() && i < container.getChildCount(); i++) releaseRow(container.getChildAt(i));
                    return;
                }
                if (!trackList(container)) return;
                for (int i = 0; active() && i < container.getChildCount(); i++) {
                    View row = container.getChildAt(i);
                    int position = bindings.position(container, row);
                    if (position < 0) releaseRow(row);
                    else decorate(row, container, adapter, position);
                }
            } catch (ReflectiveOperationException failure) { throw new IllegalStateException("Homepage recycler replay", failure); }
            return;
        }
        ListView list = (ListView) container;
        if (list.getChildCount() > HomeCapsuleSettings.MAX_ROWS)
            throw new RejectedExecutionException("Homepage capsule visible row capacity");
        ListAdapter adapter = null;
        int offset = 0;
        if (card) {
            adapter = list.getAdapter();
            offset = list.getFirstVisiblePosition();
            if (adapter instanceof HeaderViewListAdapter wrapper) {
                offset -= wrapper.getHeadersCount();
                adapter = wrapper.getWrappedAdapter();
            }
        }
        if (card && !groups.supports(adapter)) {
            // No grouping contract for a legacy or not-yet-installed adapter. Keep
            // native visuals and clear only cards that this generation already owned.
            if (lists.containsKey(list)) {
                for (int i = 0; active() && i < list.getChildCount(); i++) releaseRow(list.getChildAt(i));
            }
            return;
        }
        if (!trackList(list)) return;
        for (int i = 0; active() && i < list.getChildCount(); i++)
            decorate(list.getChildAt(i), list, adapter, offset + i);
    }

    private void decorate(View row, ViewGroup list, Object adapter, int position) {
        if (!active()) return;
        int rowId = row.getId();
        if (rowId != bindings.rowId && rowId != bindings.folderRowId) {
            releaseRow(row);
            return;
        }
        int edges = HomeConversationGroups.SINGLE;
        if (card) {
            try { edges = groups.edges(adapter, position); }
            catch (IllegalAccessException failure) { throw new IllegalStateException("Homepage card source access", failure); }
        }
        Object current = row.getTag(ROW_TAG);
        if (current instanceof RowState state && state.owner.get() == this) {
            state.apply(row, list, edges);
            return;
        }
        if (rows.size() >= HomeCapsuleSettings.MAX_ROWS)
            throw new RejectedExecutionException("Homepage capsule row capacity");
        if (shadow > 0 && shadows.size() >= HomeCapsuleSettings.MAX_ROWS) {
            Iterator<Shadow> expired = shadows.keySet().iterator();
            while (expired.hasNext()) {
                Shadow old = expired.next();
                if (old.rowGone()) { old.close(); expired.remove(); }
            }
            if (shadows.size() >= HomeCapsuleSettings.MAX_ROWS)
                throw new RejectedExecutionException("Homepage capsule shadow capacity");
        }
        RowState state = new RowState(this, row);
        if (state.shadow != null) shadows.put(state.shadow, Boolean.TRUE);
        rows.put(row, Boolean.TRUE);
        row.setTag(ROW_TAG, state); // Retain rollback obligation before any fallible UI writes.
        state.install(row, list, edges);
    }

    private void releaseRow(View row) {
        if (row.getTag(ROW_TAG) instanceof RowState state && state.owner.get() == this) {
            state.restore(row);
            if (state.shadow != null) shadows.remove(state.shadow);
            rows.remove(row);
        }
    }

    private void releaseList(ViewGroup list) {
        if (list.getTag(LIST_TAG) instanceof ListState state && state.owner.get() == this) {
            list.removeOnAttachStateChangeListener(state);
            list.setTag(LIST_TAG, null);
        }
    }

    private void restoreRows() {
        RuntimeException failure = null;
        Iterator<View> rowIterator = rows.keySet().iterator();
        while (rowIterator.hasNext()) {
            View row = rowIterator.next();
            try {
                if (row.getTag(ROW_TAG) instanceof RowState state && state.owner.get() == this) state.restore(row);
                rowIterator.remove();
            } catch (RuntimeException error) { if (failure == null) failure = error; else failure.addSuppressed(error); }
        }
        Iterator<ViewGroup> listIterator = lists.keySet().iterator();
        while (listIterator.hasNext()) {
            try { releaseList(listIterator.next()); listIterator.remove(); }
            catch (RuntimeException error) { if (failure == null) failure = error; else failure.addSuppressed(error); }
        }
        Iterator<Shadow> shadowIterator = shadows.keySet().iterator();
        while (shadowIterator.hasNext()) {
            try { shadowIterator.next().close(); shadowIterator.remove(); }
            catch (RuntimeException error) { if (failure == null) failure = error; else failure.addSuppressed(error); }
        }
        restored = rows.isEmpty() && lists.isEmpty() && shadows.isEmpty();
        if (failure != null) throw failure; // Failures stay indexed and charged until explicit retry.
    }

    @Override public void close() {
        stopped = true;
        updates.close();
        if (restored) return; // Repeated scope cleanup must not enqueue a new restore forever.
        if (Looper.myLooper() == Looper.getMainLooper()) restoreRows();
        else if (!cleanup.post("restore", 0, this::restoreRows)) throw new RejectedExecutionException("Homepage capsule cleanup capacity");
    }

    @Override public boolean cleanupComplete() {
        return stopped && restored && updates.outstandingCount() == 0 && cleanup.outstandingCount() == 0;
    }

    private static final class ListState implements View.OnAttachStateChangeListener {
        private final WeakReference<HomeCapsuleRuntime> owner;
        ListState(HomeCapsuleRuntime owner) { this.owner = new WeakReference<>(owner); }
        @Override public void onViewAttachedToWindow(View view) {
            HomeCapsuleRuntime runtime = owner.get();
            if (runtime != null && runtime.active()) {
                try { runtime.decorateVisible((ViewGroup) view); }
                catch (RuntimeException failure) { runtime.fail(failure); }
            }
        }
        @Override public void onViewDetachedFromWindow(View view) { }
    }

    private static final class RowState extends ViewOutlineProvider implements View.OnLayoutChangeListener {
        private final WeakReference<HomeCapsuleRuntime> owner;
        private final ViewOutlineProvider originalOutline;
        private final boolean originalClip;
        private final Border border = new Border();
        private float density;
        private int mode;
        private MonetUiTheme.Snapshot palette;
        private int horizontal, vertical;
        private float radius;
        private int edges = HomeConversationGroups.SINGLE;
        private final Shadow shadow;
        RowState(HomeCapsuleRuntime owner, View row) {
            this.owner = new WeakReference<>(owner);
            originalOutline = row.getOutlineProvider();
            originalClip = row.getClipToOutline();
            shadow = owner.shadow > 0 ? new Shadow(this.owner, row, owner.shadow) : null;
        }

        void install(View row, ViewGroup list, int edges) {
            row.addOnLayoutChangeListener(this);
            row.getOverlay().add(border);
            apply(row, list, edges);
        }
        void apply(View row, ViewGroup list, int edges) {
            HomeCapsuleRuntime runtime = owner.get();
            if (runtime == null || !runtime.active()) return;
            var resources = row.getResources();
            float nextDensity = resources.getDisplayMetrics().density;
            int nextMode = resources.getConfiguration().uiMode;
            MonetUiTheme.Snapshot nextPalette = MonetUiTheme.snapshot();
            if (density != nextDensity || mode != nextMode || palette != nextPalette || this.edges != edges) {
                this.edges = edges;
                density = nextDensity; mode = nextMode; palette = nextPalette;
                horizontal = Math.round(8 * density); vertical = Math.round(4 * density); radius = 24 * density;
                boolean dark = (mode & 0x30) == 0x20;
                border.configure(horizontal, vertical, radius, density,
                        MonetUiTheme.color(row.getContext(), MonetPalette.Role.DIVIDER, dark ? 0x38ffffff : 0x22000000),
                        runtime.glass ? Highlight.DIRECTIONAL : Highlight.NONE, dark, edges);
                row.invalidateOutline();
            }
            if (row.getOutlineProvider() != this) row.setOutlineProvider(this);
            if (!row.getClipToOutline()) row.setClipToOutline(true);
            size(row);
            if (shadow != null) shadow.attach(list);
        }

        private void size(View row) {
            Rect bounds = border.getBounds();
            int width = row.getWidth(), height = row.getHeight();
            if (bounds.right != width || bounds.bottom != height) {
                border.setBounds(0, 0, width, height);
                row.invalidateOutline();
            }
            if (shadow != null) shadow.geometry(width, height, horizontal, vertical, radius, density, edges);
        }

        @Override public void getOutline(View row, Outline outline) {
            int x = Math.min(horizontal, row.getWidth() / 4), y = Math.min(vertical, row.getHeight() / 4);
            float rounded = Math.min(radius, (row.getHeight() - 2 * y) / 2f);
            outline.setRoundRect(x, (edges & HomeConversationGroups.FIRST) != 0 ? y : -Math.round(rounded),
                    row.getWidth() - x, (edges & HomeConversationGroups.LAST) != 0
                            ? row.getHeight() - y : row.getHeight() + Math.round(rounded), rounded);
            // A clipping shape is not an opaque caster: immersive/native rows can be transparent.
            outline.setAlpha(0f);
        }

        @Override public void onLayoutChange(View row, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
            HomeCapsuleRuntime runtime = owner.get();
            if (runtime != null && runtime.active() && (r - l != or - ol || b - t != ob - ot)) size(row);
        }

        void restore(View row) {
            if (shadow != null) shadow.close();
            row.removeOnLayoutChangeListener(this);
            row.getOverlay().remove(border);
            if (row.getOutlineProvider() == this) {
                row.setOutlineProvider(originalOutline);
                if (row.getClipToOutline()) row.setClipToOutline(originalClip);
            }
            if (row.getTag(ROW_TAG) == this) row.setTag(ROW_TAG, null);
        }
    }

}
