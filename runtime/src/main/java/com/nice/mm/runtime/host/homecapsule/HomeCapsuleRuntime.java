package com.nice.mm.runtime.host.homecapsule;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Path;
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
 * The outline only clips content; list overlays draw exterior shadows and row overlays draw glass rims
 * without changing native Z, filtering content or taking background ownership from Monet/immersive.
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
    private final boolean card;
    private HomeConversationGroups groups;
    private final Handler main = new Handler(Looper.getMainLooper());
    // A Drawable's callback may reach ViewOverlay -> View. Do not retain RowState in
    // weak-map values: each row owns its state via ROW_TAG; indexes contain scalars.
    private final WeakHashMap<View, Boolean> rows = new WeakHashMap<>();
    private final WeakHashMap<ListView, Boolean> lists = new WeakHashMap<>();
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
        HomeCapsuleRuntime owner = new HomeCapsuleRuntime(context, application);
        context.own(owner);
        BudgetCache<String, Boolean> reservation = context.cache(owner);
        reservation.put("ui-state", Boolean.TRUE, HomeCapsuleSettings.STATE_BYTES);
        owner.start();
    }

    private boolean active() { return !stopped && context.isActive(); }

    private void start() throws Exception {
        if (card) groups = new HomeConversationGroups(application.getClassLoader());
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
                    try { if (trackList(list)) decorate(row, list, call.receiver(), ((Number) call.argument(0)).intValue()); }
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
        for (int i = 0; active() && i < list.getChildCount(); i++)
            decorate(list.getChildAt(i), list, adapter, offset + i);
    }

    private void decorate(View row, ListView list, Object adapter, int position) {
        if (!active() || row.getId() != ROW && row.getId() != FOLDER_ROW) return;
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
                if (old.row.get() == null) { old.close(); expired.remove(); }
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
        private int edges = HomeConversationGroups.SINGLE;
        private final Shadow shadow;
        RowState(HomeCapsuleRuntime owner, View row) {
            this.owner = new WeakReference<>(owner);
            originalOutline = row.getOutlineProvider();
            originalClip = row.getClipToOutline();
            shadow = owner.shadow > 0 ? new Shadow(this.owner, row, owner.shadow) : null;
        }

        void install(View row, ListView list, int edges) {
            row.addOnLayoutChangeListener(this);
            row.getOverlay().add(border);
            apply(row, list, edges);
        }
        void apply(View row, ListView list, int edges) {
            HomeCapsuleRuntime runtime = owner.get();
            if (runtime == null || !runtime.active()) return;
            float nextDensity = row.getResources().getDisplayMetrics().density;
            int nextMode = row.getResources().getConfiguration().uiMode;
            MonetUiTheme.Snapshot nextPalette = MonetUiTheme.snapshot();
            if (density != nextDensity || mode != nextMode || palette != nextPalette || this.edges != edges) {
                this.edges = edges;
                density = nextDensity; mode = nextMode; palette = nextPalette;
                horizontal = Math.round(8 * density); vertical = Math.round(4 * density); radius = 24 * density;
                boolean dark = (mode & 0x30) == 0x20;
                border.configure(horizontal, vertical, radius, density,
                        MonetUiTheme.color(row.getContext(), MonetPalette.Role.DIVIDER, dark ? 0x38ffffff : 0x22000000),
                        runtime.glass, dark, edges);
                row.invalidateOutline();
            }
            if (row.getOutlineProvider() != this) row.setOutlineProvider(this);
            if (!row.getClipToOutline()) row.setClipToOutline(true);
            size(row);
            if (shadow != null) shadow.attach(list);
        }

        private void size(View row) {
            Rect bounds = border.getBounds();
            if (bounds.right != row.getWidth() || bounds.bottom != row.getHeight()) {
                border.setBounds(0, 0, row.getWidth(), row.getHeight());
                row.invalidateOutline();
            }
            if (shadow != null) shadow.geometry(row.getWidth(), row.getHeight(), horizontal, vertical, radius, density, edges);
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

    /** Exterior-only decoration in list coordinates, never an elevated/opaque conversation row. */
    private static final class Shadow extends Drawable {
        private static final int LAYERS = 6;
        private final WeakReference<HomeCapsuleRuntime> owner;
        private final WeakReference<View> row;
        private final int strength;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path interior = new Path();
        private final RectF card = new RectF();
        private final RectF[] layers = new RectF[LAYERS];
        private final float[] radii = new float[LAYERS];
        private WeakReference<ListView> host = new WeakReference<>(null);
        private boolean installed, closed;
        private int width, height, drawableAlpha = 255, edges = -1;
        private float radius = -1, density = -1;

        Shadow(WeakReference<HomeCapsuleRuntime> owner, View row, int strength) {
            this.owner = owner; this.row = new WeakReference<>(row); this.strength = strength;
            paint.setColor(0xff000000); paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < LAYERS; i++) layers[i] = new RectF();
        }
        void attach(ListView list) {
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
        void geometry(int width, int height, int horizontal, int vertical, float radius, float density, int edges) {
            float x = Math.min(horizontal, width / 4), y = Math.min(vertical, height / 4);
            float rounded = Math.min(radius, (height - 2 * y) / 2f);
            if (this.width == width && this.height == height && this.radius == rounded && this.density == density && this.edges == edges) return;
            this.width = width; this.height = height; this.radius = rounded; this.density = density; this.edges = edges;
            float top = (edges & HomeConversationGroups.FIRST) != 0 ? y : -rounded;
            float bottom = (edges & HomeConversationGroups.LAST) != 0 ? height - y : height + rounded;
            card.set(x, top, width - x, bottom);
            interior.rewind(); interior.addRoundRect(card, rounded, rounded, Path.Direction.CW);
            float spread = strength * .75f * density, offset = strength * .2f * density;
            for (int i = 0; i < LAYERS; i++) {
                float edge = spread * (LAYERS - i) / LAYERS;
                // Extend each painted layer too, not only its interior exclusion. At a
                // joined edge the entire corner (including spread) must stay outside
                // this row; a per-row vertical shadow offset would reopen the seam.
                float layerTop = (edges & HomeConversationGroups.FIRST) != 0
                        ? y - edge + offset : -rounded - edge;
                float layerBottom = (edges & HomeConversationGroups.LAST) != 0
                        ? height - y + edge + offset : height + rounded + edge;
                layers[i].set(x - edge, layerTop, width - x + edge, layerBottom);
                radii[i] = rounded + edge;
            }
            ListView list = host.get();
            if (list != null) setBounds(0, 0, list.getWidth(), list.getHeight());
            invalidateSelf();
        }
        @Override public void draw(Canvas canvas) {
            HomeCapsuleRuntime runtime = owner.get(); View view = row.get(); ListView list = host.get();
            if (closed || !installed || runtime == null || !runtime.active() || view == null || list == null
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
        private void remove() {
            ListView list = host.get();
            if (installed && list != null) list.getOverlay().remove(this);
            installed = false; host.clear();
        }
        void close() {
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

    private static final class Border extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rectangle = new RectF();
        private final RectF inner = new RectF();
        private int horizontal, vertical, color;
        private float radius, density;
        private boolean glass, dark;
        private int edges;
        private Shader lighting;
        Border() { paint.setStyle(Paint.Style.STROKE); }
        void configure(int horizontal, int vertical, float radius, float density, int color, boolean glass, boolean dark, int edges) {
            this.horizontal = horizontal; this.vertical = vertical; this.radius = radius;
            this.density = density; this.color = color; this.glass = glass; this.dark = dark; this.edges = edges;
            onBoundsChange(getBounds());
            invalidateSelf();
        }
        @Override protected void onBoundsChange(Rect bounds) {
            float half = density / 2f;
            int x = Math.min(horizontal, bounds.width() / 4), y = Math.min(vertical, bounds.height() / 4);
            float rounded = Math.min(radius, (bounds.height() - 2 * y) / 2f);
            rectangle.set(x + half, (edges & HomeConversationGroups.FIRST) != 0 ? y + half : -rounded,
                    bounds.right - x - half, (edges & HomeConversationGroups.LAST) != 0
                            ? bounds.bottom - y - half : bounds.bottom + rounded);
            inner.set(rectangle.left + 2 * density, rectangle.top + 2 * density,
                    rectangle.right - 2 * density, rectangle.bottom - 2 * density);
            // Only geometry/configuration changes allocate a shader, never bind/draw.
            // Joined sides need the same light at both ends of every row. A vertical
            // gradient restarting per row creates a bright/dark seam even without a gap.
            boolean joined = edges != HomeConversationGroups.SINGLE;
            lighting = glass && !rectangle.isEmpty() ? new LinearGradient(
                    joined ? rectangle.left : 0, joined ? 0 : rectangle.top,
                    joined ? rectangle.right : 0, joined ? 0 : rectangle.bottom,
                    new int[]{dark ? 0xb3ffffff : 0xe6ffffff, 0x10ffffff, dark ? 0x70000000 : 0x48000000},
                    new float[]{0, .45f, 1}, Shader.TileMode.CLAMP) : null;
        }
        @Override public void draw(Canvas canvas) {
            if (rectangle.isEmpty()) return;
            float rounded = Math.min(radius, edges == HomeConversationGroups.SINGLE
                    ? rectangle.height() / 2f
                    : (getBounds().height() - 2 * Math.min(vertical, getBounds().height() / 4)) / 2f);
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
