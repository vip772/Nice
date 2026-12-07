package com.nice.mm.runtime.host.homecapsule;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ListView;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.HomeCapsuleSettings;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.lifecycle.BudgetCache;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.KeyedCallbacks;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.host.monet.MonetUiTheme;
import com.nice.mm.runtime.platform.FeatureUi;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Iterator;
import java.util.WeakHashMap;
import java.util.concurrent.RejectedExecutionException;

/**
 * Decorates native conversation rows, never a replacement list or wrapper. Background,
 * foreground, content, geometry, native tags and touch handlers stay with their owners.
 * The outline supplies hardware elevation shadows; the overlay adds glass rim lighting
 * without filtering the content or taking background ownership from Monet/immersive.
 * No bitmap, software layer, draw hook, animation or per-frame traversal is used.
 */
public final class HomeCapsuleRuntime implements DeferredCleanup {
    private static final int ROW_TAG = 0x7e0f4e63;
    private static final int LIST_TAG = 0x7e0f4e64;
    private static final String LIST = "com.tencent.mm.ui.conversation.ConversationListView";
    private static final String LAUNCHER = "com.tencent.mm.ui.LauncherUI";
    private static final int ROW = 0x7f0a16a8; // cj0: a2v/a2w
    private static final int FOLDER_ROW = 0x7f0a16a9; // cj1: e4u
    private static final ResourceBudget UPDATE_BUDGET = new ResourceBudget(1, 1, 1);
    private static final ResourceBudget CLEANUP_BUDGET = new ResourceBudget(1, 1, 1);

    private final FeatureContext context;
    private final Application application;
    private final int shadow;
    private final boolean glass;
    private final Handler main = new Handler(Looper.getMainLooper());
    // A Drawable's callback may reach ViewOverlay -> View. Do not retain RowState in
    // weak-map values: each row owns its state via ROW_TAG; indexes contain scalars.
    private final WeakHashMap<View, Boolean> rows = new WeakHashMap<>();
    private final WeakHashMap<ListView, Boolean> lists = new WeakHashMap<>();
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
        HomeCapsuleRuntime owner = new HomeCapsuleRuntime(context, application);
        context.own(owner);
        BudgetCache<String, Boolean> reservation = context.cache(owner);
        reservation.put("ui-state", Boolean.TRUE, HomeCapsuleSettings.STATE_BYTES);
        owner.start();
    }

    private boolean active() { return !stopped && context.isActive(); }

    private void start() throws Exception {
        for (String name : new String[]{"jo5.y0", "com.tencent.mm.ui.conversation.o2"}) {
            Method method = Class.forName(name, false, application.getClassLoader()).getDeclaredMethod(
                    "getView", int.class, View.class, ViewGroup.class);
            if (method.getReturnType() != View.class || Modifier.isStatic(method.getModifiers())
                    || Modifier.isAbstract(method.getModifiers()))
                throw new IllegalStateException("Unsupported homepage capsule binding");
            context.modify(method, call -> {
                Object result = call.proceed(); // native receiver, arguments, result and exceptions unchanged
                if (active() && Looper.myLooper() == Looper.getMainLooper()
                        && result instanceof View row && call.argument(2) instanceof ListView list
                        && LIST.equals(list.getClass().getName())) {
                    try { if (trackList(list)) decorate(row); }
                    catch (RuntimeException failure) { fail(failure); }
                }
                return result;
            });
        }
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
        if (view instanceof ListView list) {
            if (LIST.equals(list.getClass().getName()) && trackList(list)) decorateVisible(list);
            return; // Never scan message, contact or list-item subtrees.
        }
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount() && remaining[0] > 0; i++)
                visit(group.getChildAt(i), remaining, depth + 1);
    }

    private boolean trackList(ListView list) {
        if (lists.containsKey(list)) return true;
        Context host = list.getContext();
        for (int depth = 0; depth < 8 && host instanceof ContextWrapper wrapper
                && !(host instanceof Activity); depth++) {
            Context next = wrapper.getBaseContext();
            if (next == host) break;
            host = next;
        }
        if (!(host instanceof Activity) || !LAUNCHER.equals(host.getClass().getName())) return false;
        Iterator<ListView> iterator = lists.keySet().iterator();
        while (iterator.hasNext()) {
            ListView old = iterator.next();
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

    private void decorateVisible(ListView list) {
        if (list.getChildCount() > HomeCapsuleSettings.MAX_ROWS)
            throw new RejectedExecutionException("Homepage capsule visible row capacity");
        for (int i = 0; active() && i < list.getChildCount(); i++) decorate(list.getChildAt(i));
    }

    private void decorate(View row) {
        if (!active() || row.getId() != ROW && row.getId() != FOLDER_ROW) return;
        Object current = row.getTag(ROW_TAG);
        if (current instanceof RowState state && state.owner.get() == this) {
            state.apply(row);
            return;
        }
        if (rows.size() >= HomeCapsuleSettings.MAX_ROWS)
            throw new RejectedExecutionException("Homepage capsule row capacity");
        RowState state = new RowState(this, row);
        rows.put(row, Boolean.TRUE);
        row.setTag(ROW_TAG, state); // Retain rollback obligation before any fallible UI writes.
        state.install(row);
    }

    private void releaseList(ListView list) {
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
        Iterator<ListView> listIterator = lists.keySet().iterator();
        while (listIterator.hasNext()) {
            try { releaseList(listIterator.next()); listIterator.remove(); }
            catch (RuntimeException error) { if (failure == null) failure = error; else failure.addSuppressed(error); }
        }
        restored = rows.isEmpty() && lists.isEmpty();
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
                try { runtime.decorateVisible((ListView) view); }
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
        private float originalElevation;
        private float appliedElevation = Float.NaN;
        RowState(HomeCapsuleRuntime owner, View row) {
            this.owner = new WeakReference<>(owner);
            originalOutline = row.getOutlineProvider();
            originalClip = row.getClipToOutline();
            originalElevation = row.getElevation();
        }

        void install(View row) {
            row.addOnLayoutChangeListener(this);
            row.getOverlay().add(border);
            apply(row);
        }

        void apply(View row) {
            HomeCapsuleRuntime runtime = owner.get();
            if (runtime == null || !runtime.active()) return;
            float nextDensity = row.getResources().getDisplayMetrics().density;
            int nextMode = row.getResources().getConfiguration().uiMode;
            MonetUiTheme.Snapshot nextPalette = MonetUiTheme.snapshot();
            if (density != nextDensity || mode != nextMode || palette != nextPalette) {
                density = nextDensity; mode = nextMode; palette = nextPalette;
                horizontal = Math.round(8 * density); vertical = Math.round(4 * density); radius = 24 * density;
                boolean dark = (mode & 0x30) == 0x20;
                border.configure(horizontal, vertical, radius, density,
                        MonetUiTheme.color(row.getContext(), MonetPalette.Role.DIVIDER, dark ? 0x38ffffff : 0x22000000),
                        runtime.glass, dark);
                row.invalidateOutline();
            }
            if (row.getOutlineProvider() != this) row.setOutlineProvider(this);
            if (!row.getClipToOutline()) row.setClipToOutline(true);
            if (runtime.shadow > 0) {
                float elevation = row.getElevation();
                if (!Float.isNaN(appliedElevation) && elevation != appliedElevation) originalElevation = elevation;
                appliedElevation = originalElevation + runtime.shadow * 2f * density;
                if (elevation != appliedElevation) row.setElevation(appliedElevation);
            }
            size(row);
        }

        private void size(View row) {
            Rect bounds = border.getBounds();
            if (bounds.right != row.getWidth() || bounds.bottom != row.getHeight()) {
                border.setBounds(0, 0, row.getWidth(), row.getHeight());
                row.invalidateOutline();
            }
        }

        @Override public void getOutline(View row, Outline outline) {
            int x = Math.min(horizontal, row.getWidth() / 4), y = Math.min(vertical, row.getHeight() / 4);
            outline.setRoundRect(x, y, row.getWidth() - x, row.getHeight() - y,
                    Math.min(radius, (row.getHeight() - 2 * y) / 2f));
            outline.setAlpha(1f); // Hardware shadow opacity, independent from background alpha.
        }

        @Override public void onLayoutChange(View row, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
            HomeCapsuleRuntime runtime = owner.get();
            if (runtime != null && runtime.active() && (r - l != or - ol || b - t != ob - ot)) size(row);
        }

        void restore(View row) {
            row.removeOnLayoutChangeListener(this);
            row.getOverlay().remove(border);
            if (row.getOutlineProvider() == this) {
                row.setOutlineProvider(originalOutline);
                if (row.getClipToOutline()) row.setClipToOutline(originalClip);
            }
            // A native/foreign later Z write is not ours to undo. Keep translationZ untouched.
            if (!Float.isNaN(appliedElevation) && row.getElevation() == appliedElevation)
                row.setElevation(originalElevation);
            if (row.getTag(ROW_TAG) == this) row.setTag(ROW_TAG, null);
        }
    }

    private static final class Border extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rectangle = new RectF();
        private final RectF inner = new RectF();
        private int horizontal, vertical, color;
        private float radius, density;
        private boolean glass, dark;
        private Shader lighting;
        Border() { paint.setStyle(Paint.Style.STROKE); }
        void configure(int horizontal, int vertical, float radius, float density, int color, boolean glass, boolean dark) {
            this.horizontal = horizontal; this.vertical = vertical; this.radius = radius;
            this.density = density; this.color = color; this.glass = glass; this.dark = dark;
            onBoundsChange(getBounds());
            invalidateSelf();
        }
        @Override protected void onBoundsChange(Rect bounds) {
            float half = density / 2f;
            int x = Math.min(horizontal, bounds.width() / 4), y = Math.min(vertical, bounds.height() / 4);
            rectangle.set(x + half, y + half, bounds.right - x - half, bounds.bottom - y - half);
            inner.set(rectangle.left + 2 * density, rectangle.top + 2 * density,
                    rectangle.right - 2 * density, rectangle.bottom - 2 * density);
            // Only geometry/configuration changes allocate a shader, never bind/draw.
            lighting = glass && !rectangle.isEmpty() ? new LinearGradient(0, rectangle.top, 0, rectangle.bottom,
                    new int[]{dark ? 0xb3ffffff : 0xe6ffffff, 0x10ffffff, dark ? 0x70000000 : 0x48000000},
                    new float[]{0, .45f, 1}, Shader.TileMode.CLAMP) : null;
        }
        @Override public void draw(Canvas canvas) {
            if (rectangle.isEmpty()) return;
            float rounded = Math.min(radius, rectangle.height() / 2f);
            paint.setShader(null); paint.setStrokeWidth(density); paint.setColor(color);
            canvas.drawRoundRect(rectangle, rounded, rounded, paint);
            if (lighting != null) {
                // Edge-only optics leave labels, avatars, unread badges and native press state clear.
                paint.setColor(0xffffffff); paint.setShader(lighting);
                canvas.drawRoundRect(rectangle, rounded, rounded, paint);
                if (!inner.isEmpty()) {
                    paint.setAlpha(72); paint.setStrokeWidth(3 * density);
                    float innerRadius = Math.max(0, rounded - 2 * density);
                    canvas.drawRoundRect(inner, innerRadius, innerRadius, paint);
                }
                paint.setShader(null);
            }
        }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @SuppressWarnings("deprecation")
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
