package com.nice.mm.runtime.platform;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.TextView;
import com.nice.mm.core.feature.FeatureController;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureRegistry;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.concurrent.TimeUnit;

/** Diagnostic build only. One authorized process, one launcher window, no text or image data. */
public final class ColdStartProbe implements FeatureRegistry.InstallObserver {
    public static final String REQUEST = "coldStartProbeHostElapsed";
    public static final String ARMED = "coldStartProbeArmed";
    private static final String TAG = "NiceColdStart";
    private static final String LAUNCHER = "com.tencent.mm.ui.LauncherUI";
    private static final long WINDOW_MS = 120_000L;
    private static final int MAX_WATCHES_PER_SURFACE = 4;
    private static final int MAX_ADMISSIONS_PER_SURFACE = 12;
    public enum Surface { HOME_BAR, HOME_LIST, HOME_TEXT, HOME_HEADER, HOME_EXTENSION, HOME_BACKGROUND, HOME_MONET }
    private static final int SURFACES = Surface.values().length;
    private static volatile ColdStartProbe active;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable deadline = this::finish;
    private final long origin;
    private final long expires;
    private final String session;
    private final Events steps = new Events(48);
    // Reserve eight full installer traversals. UI and stage events never compete for these slots.
    private final Events installs = new Events(FeatureDefinitions.all().size() * 2 * 8);
    private final Events ui = new Events(SURFACES * 4);
    private final boolean[] applied = new boolean[SURFACES], predrawn = new boolean[SURFACES], presented = new boolean[SURFACES];
    private final int[] admissions = new int[SURFACES];
    private final ArrayList<Watch> watches = new ArrayList<>(SURFACES * MAX_WATCHES_PER_SURFACE);
    private WeakReference<View> window;
    private boolean finished;

    private ColdStartProbe(long origin, long configStarted, long ready, int attempts) {
        this.origin = origin;
        expires = ready + TimeUnit.MILLISECONDS.toNanos(WINDOW_MS);
        session = android.os.Process.myPid() + ":" + origin;
        add(steps, origin, "runtime_created");
        add(steps, configStarted, "first_snapshot_attempt");
        add(steps, ready, "config_ready attempts=" + attempts);
    }

    public static void start(long origin, long configStarted, long ready, int attempts) {
        ColdStartProbe probe = new ColdStartProbe(origin, configStarted, ready, attempts);
        if (!probe.main.postDelayed(probe.deadline, WINDOW_MS)) return;
        active = probe;
        Log.i(TAG, "session=" + probe.session + " active window_ms=" + WINDOW_MS);
    }
    public static ColdStartProbe forRuntime(long origin) {
        ColdStartProbe probe = active;
        return probe != null && probe.origin == origin ? probe : null;
    }
    private static long now() { return SystemClock.elapsedRealtimeNanos(); }
    public static boolean observing() { return active != null; }
    private boolean inWindow() { return active == this && now() <= expires; }

    public void phase(String event) { if (inWindow()) add(steps, now(), event); }
    @Override public void beginInstall(String id) {
        if (inWindow()) add(installs, now(), "install_begin id=" + id);
    }
    @Override public void endInstall(String id, FeatureController.State state) {
        if (inWindow()) add(installs, now(), "install_end id=" + id + " state=" + state.name());
    }

    public static void visible(Surface surface, View view) { watch(surface, view, null, null); }
    public static void background(Surface surface, View view, Drawable target) {
        if (target != null) watch(surface, view, target, null);
    }
    public static void text(Surface surface, View view, int target) {
        watch(surface, view, null, target);
    }
    private static void watch(Surface surface, View view, Drawable background, Integer text) {
        ColdStartProbe probe = active;
        if (probe == null || !probe.inWindow() || Looper.myLooper() != Looper.getMainLooper()) return;
        try { probe.armView(surface, view, background, text); }
        catch (RuntimeException ignored) { /* Diagnostic failure cannot interrupt a host write. */ }
    }
    private void armView(Surface surface, View view, Drawable background, Integer text) {
        int slot = surface.ordinal();
        if (presented[slot] || admissions[slot] >= MAX_ADMISSIONS_PER_SURFACE || launcherOf(view) == null) return;
        int count = 0;
        Watch detached = null;
        for (Watch watch : watches) if (watch.surface == surface) {
            View previous = watch.target.get();
            if (previous == view) { watch.rebind(background, text); return; }
            if (previous == null || !previous.isAttachedToWindow()) detached = watch;
            count++;
        }
        if (count == MAX_WATCHES_PER_SURFACE) {
            if (!view.isAttachedToWindow() || detached == null) return;
            detached.remove();
        }
        if (!applied[slot]) {
            applied[slot] = true;
            add(ui, now(), "ui_applied surface=" + surface);
        }
        Watch watch = new Watch(surface, view, background, text);
        admissions[slot]++;
        watches.add(watch);
        try {
            view.addOnAttachStateChangeListener(watch);
            if (view.isAttachedToWindow()) watch.onViewAttachedToWindow(view);
        } catch (RuntimeException ignored) { watch.remove(); }
    }
    private static Activity launcherOf(View view) {
        Context context = view.getContext();
        for (int depth = 0; depth < 8 && context != null; depth++) {
            if (context instanceof Activity a) return LAUNCHER.equals(a.getClass().getName()) && !a.isDestroyed() && !a.isFinishing() ? a : null;
            if (!(context instanceof ContextWrapper wrapper)) break;
            Context base = wrapper.getBaseContext();
            if (base == context) break;
            context = base;
        }
        Activity a = HostRecoverySignals.resumedActivity();
        return a != null && LAUNCHER.equals(a.getClass().getName()) && !a.isDestroyed() && !a.isFinishing() ? a : null;
    }

    private final class Watch implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
        final Surface surface;
        final WeakReference<View> target;
        WeakReference<Drawable> background;
        Integer text;
        final Rect bounds = new Rect();
        final Runnable commit = this::frameCommitted;
        ViewTreeObserver observer;
        boolean commitPending;
        int mutation, preDrawMutation;
        boolean removed;
        Watch(Surface surface, View view, Drawable background, Integer text) {
            this.surface = surface;
            target = new WeakReference<>(view);
            rebind(background, text);
        }
        void rebind(Drawable background, Integer text) {
            if ((this.background == null ? null : this.background.get()) != background
                    || !java.util.Objects.equals(this.text, text)) {
                this.background = background == null ? null : new WeakReference<>(background);
                this.text = text;
                mutation++;
            }
        }
        @Override public void onViewAttachedToWindow(View view) {
            if (removed || observer != null) return;
            observer = view.getViewTreeObserver();
            if (observer.isAlive()) observer.addOnPreDrawListener(this);
        }
        @Override public void onViewDetachedFromWindow(View view) { remove(); }
        View visibleRoot() {
            View view = target.get();
            if (removed || !inWindow() || view == null || !view.isAttachedToWindow()
                    || !view.isShown() || view.getAlpha() <= 0f || view.getWindowVisibility() != View.VISIBLE
                    || !view.getGlobalVisibleRect(bounds)) return null;
            if (background != null && (background.get() == null || background.get() != view.getBackground())) return null;
            if (text != null && view instanceof TextView label && label.getCurrentTextColor() != text) return null;
            Activity launcher = launcherOf(view);
            View root = view.getRootView();
            if (launcher == null || launcher.getWindow().peekDecorView() != root) return null;
            if (window == null) window = new WeakReference<>(root);
            return window.get() == root ? root : null;
        }
        @Override public boolean onPreDraw() {
            try {
                if (!inWindow()) { remove(); return true; }
                View root = visibleRoot();
                if (root == null) return true;
                if (!predrawn[surface.ordinal()]) {
                    predrawn[surface.ordinal()] = true;
                    add(ui, now(), "ui_visible_predraw surface=" + surface + " window=" + System.identityHashCode(root));
                }
                if (Build.VERSION.SDK_INT >= 29 && root.isHardwareAccelerated()) {
                    if (!commitPending) {
                        preDrawMutation = mutation;
                        observer.registerFrameCommitCallback(commit);
                        commitPending = true;
                    }
                } else remove(); // Older/software paths have pre-draw evidence only.
            } catch (RuntimeException ignored) { remove(); }
            return true; // Never suppress or request a frame.
        }
        private void frameCommitted() {
            if (Looper.myLooper() != Looper.getMainLooper()) { main.post(this::frameCommitted); return; }
            if (removed) return;
            commitPending = false;
            if (preDrawMutation != mutation) return;
            try {
                View root = visibleRoot();
                if (root != null) observeFrame("ui_frame_committed", root);
            } catch (RuntimeException ignored) { remove(); }
        }
        private void observeFrame(String event, View root) {
            if (presented[surface.ordinal()]) return;
            presented[surface.ordinal()] = true;
            add(ui, now(), event + " surface=" + surface + " window=" + System.identityHashCode(root));
            for (int i = watches.size() - 1; i >= 0; i--) if (watches.get(i).surface == surface) watches.get(i).remove();
        }
        void remove() {
            if (removed) return;
            removed = true;
            watches.remove(this);
            View view = target.get();
            if (view != null) view.removeOnAttachStateChangeListener(this);
            if (observer != null && observer.isAlive()) {
                observer.removeOnPreDrawListener(this);
                if (commitPending && Build.VERSION.SDK_INT >= 29) observer.unregisterFrameCommitCallback(commit);
            }
            observer = null;
        }
    }

    private synchronized void add(Events events, long time, String event) {
        if (!finished) events.add("session=" + session + " us=" + (Math.max(0L, time - origin) / 1000L) + ' ' + event);
    }
    public void finish() {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post(this::finish); return; }
        synchronized (this) {
            if (finished) return;
            finished = true;
            if (active == this) active = null;
        }
        main.removeCallbacks(deadline);
        while (!watches.isEmpty()) watches.get(watches.size() - 1).remove();
        // Publish completed buffers after timing has stopped, never from a row callback.
        new Thread(() -> {
            steps.write(); installs.write(); ui.write();
            Log.i(TAG, "session=" + session + " done stage=" + steps.size + " install=" + installs.size
                    + " ui=" + ui.size + " dropped=" + (steps.dropped + installs.dropped + ui.dropped));
        }, "Nice-cold-output").start();
    }
    private static final class Events {
        final String[] lines;
        int size, dropped;
        Events(int capacity) { lines = new String[capacity]; }
        void add(String line) { if (size < lines.length) lines[size++] = line; else dropped++; }
        void write() { for (int i = 0; i < size; i++) Log.i(TAG, lines[i]); }
    }
}
