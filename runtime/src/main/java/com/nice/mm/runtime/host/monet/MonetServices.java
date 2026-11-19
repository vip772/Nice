package com.nice.mm.runtime.host.monet;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentCallbacks;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetPalette.Role;
import com.nice.mm.core.feature.MonetSettings;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/** Native UI adapter: bounded journal/queues, weak pages, reversible writes and no idle polling. */
public final class MonetServices implements DeferredCleanup, MonetSurfaceHandoff.Owner {
    private static final int TAG = 0x7e0f4e41;
    static final int MAX_VIEWS = 2048;
    static final int MAX_ROOTS = 32;
    static final int NODES_PER_FRAME = 48;
    static final int MAX_DEPTH = 48;
    static final int MAX_TRAVERSAL = 4096;
    private static final int JOURNAL_BYTES = 4 * 1024 * 1024;
    private static final int STATE_BYTES = 256;
    private static final int COLOR_BYTES = 1536;
    private static final int BACKGROUND_BYTES = 1024;
    private static final int MAX_COLOR_STATES = 16;

    private enum Property { TEXT, HINT, IMAGE, BUTTON, PROGRESS, PROGRESS_BACKGROUND, THUMB, TRACK }
    private record Change(ColorStateList original, ColorStateList applied) { }
    private static final class Background {
        final Drawable.ConstantState original;
        final WeakReference<Drawable> applied;
        final int nativeColor;
        Background(Drawable.ConstantState original, Drawable applied, int nativeColor) {
            this.original = original;
            this.applied = new WeakReference<>(applied);
            this.nativeColor = nativeColor;
        }
    }
    private static final class State {
        final WeakReference<MonetServices> owner;
        final WeakReference<View> view;
        final WeakReference<Activity> activity;
        final WeakReference<View> windowRoot;
        final EnumMap<Property, Change> changes = new EnumMap<>(Property.class);
        final ArrayList<Object> charges = new ArrayList<>();
        Background background;
        MonetPalette palette;
        int visit;
        int weight;
        State(MonetServices owner, View view, Activity activity, View windowRoot) {
            this.owner = new WeakReference<>(owner);
            this.view = new WeakReference<>(view);
            this.activity = new WeakReference<>(activity);
            this.windowRoot = new WeakReference<>(windowRoot);
        }
    }
    private static final class Root {
        final WeakReference<View> view, windowRoot;
        final WeakReference<Activity> activity;
        Root(View view, Activity activity, View windowRoot) {
            this.view = new WeakReference<>(view);
            this.activity = new WeakReference<>(activity);
            this.windowRoot = new WeakReference<>(windowRoot);
        }
    }
    private static final class Node {
        final WeakReference<View> view;
        final int depth;
        int child = -1;
        Node(View view, int depth) { this.view = new WeakReference<>(view); this.depth = depth; }
    }
    private static final class Bars {
        final WeakReference<Activity> activity;
        int status, navigation, appliedStatus, appliedNavigation, originalLightFlags, appliedLightFlags;
        boolean applied;
        MonetPalette palette;
        Bars(Activity activity) { this.activity = new WeakReference<>(activity); }
    }

    private final FeatureContext feature;
    private final Application application;
    private final com.nice.mm.core.lifecycle.BudgetCache<Object, Boolean> journalBudget;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayList<State> journal = new ArrayList<>();
    private final ArrayList<Bars> windows = new ArrayList<>();
    private final ArrayDeque<Root> roots = new ArrayDeque<>();
    private final ArrayDeque<Node> traversal = new ArrayDeque<>();
    private Root traversing;
    private final Field stateSpecs, stateColors;
    private final Method launcherAccessor;
    private final boolean surfaces, accents, text, bubbles, systemBars;
    private final String source, mode;
    private final int seed;
    private final AtomicBoolean palettePending = new AtomicBoolean();
    private volatile MonetPalette light, dark;
    private volatile boolean closed, cleaned;
    private boolean framePending, limitReported;
    private int writing, visit, visited, cleanupIndex, retainedBytes;
    private volatile Throwable cleanupFailure;
    private final Runnable frame = this::drain;
    private final Runnable cleanupFrame = this::drainCleanup;

    private MonetServices(FeatureContext feature, Application application) throws Exception {
        this.feature = feature;
        this.application = application;
        journalBudget = feature.cache();
        surfaces = feature.setting(MonetSettings.SURFACES);
        accents = feature.setting(MonetSettings.ACCENTS);
        text = feature.setting(MonetSettings.TEXT);
        bubbles = feature.setting(MonetSettings.BUBBLES);
        systemBars = feature.setting(MonetSettings.SYSTEM_BARS);
        source = feature.setting(MonetSettings.SOURCE);
        mode = feature.setting(MonetSettings.MODE);
        seed = MonetPalette.parseSeed(feature.setting(MonetSettings.SEED));
        // Exact stable platform fields are resolved once on the control worker. Unknown layouts fail closed.
        stateSpecs = ColorStateList.class.getDeclaredField("mStateSpecs");
        stateColors = ColorStateList.class.getDeclaredField("mColors");
        stateSpecs.setAccessible(true);
        stateColors.setAccessible(true);
        Class<?> launcher = Class.forName("com.tencent.mm.ui.LauncherUI", false, application.getClassLoader());
        launcherAccessor = launcher.getDeclaredMethod("getInstance");
        launcherAccessor.setAccessible(true);
        light = resolvePalette(false);
        dark = resolvePalette(true);
    }

    public static void install(FeatureContext feature, Application application) throws Exception {
        MonetServices owner = new MonetServices(feature, application);
        feature.own(owner);
        owner.start();
    }

    private boolean active() { return !closed && feature.isActive(); }

    private void start() throws Exception {
        Application.ActivityLifecycleCallbacks lifecycle = new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityResumed(Activity a) {
                if (active() && eligible(a)) {
                    refreshPage(a);
                    requestPalette();
                }
            }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) {
                if (active()) forget(a);
            }
        };
        feature.listen(() -> {
            application.registerActivityLifecycleCallbacks(lifecycle);
            return () -> application.unregisterActivityLifecycleCallbacks(lifecycle);
        });
        ComponentCallbacks configuration = new ComponentCallbacks() {
            @Override public void onConfigurationChanged(Configuration c) { if (active()) requestPalette(); }
            @Override public void onLowMemory() { }
        };
        feature.listen(() -> {
            application.registerComponentCallbacks(configuration);
            return () -> application.unregisterComponentCallbacks(configuration);
        });
        // Only an already-bound parent admits new children. The hook never walks a tree or resolves a page.
        feature.modify(ViewGroup.class.getDeclaredMethod("onViewAdded", View.class), call -> {
            Object result = call.proceed();
            if (onMain() && active() && call.receiver() instanceof View parent
                    && call.argument(0) instanceof View child) {
                State state = ownedState(parent);
                if (state != null) enqueue(child, state.activity.get(), state.windowRoot.get());
            }
            return result;
        });
        installSetter(TextView.class, "setTextColor", int.class, Property.TEXT);
        installSetter(TextView.class, "setTextColor", ColorStateList.class, Property.TEXT);
        installSetter(TextView.class, "setHintTextColor", int.class, Property.HINT);
        installSetter(TextView.class, "setHintTextColor", ColorStateList.class, Property.HINT);
        installSetter(ImageView.class, "setImageTintList", ColorStateList.class, Property.IMAGE);
        installSetter(CompoundButton.class, "setButtonTintList", ColorStateList.class, Property.BUTTON);
        installSetter(ProgressBar.class, "setProgressTintList", ColorStateList.class, Property.PROGRESS);
        installSetter(ProgressBar.class, "setProgressBackgroundTintList", ColorStateList.class, Property.PROGRESS_BACKGROUND);
        installSetter(SeekBar.class, "setThumbTintList", ColorStateList.class, Property.THUMB);
        installSetter(Switch.class, "setThumbTintList", ColorStateList.class, Property.THUMB);
        installSetter(Switch.class, "setTrackTintList", ColorStateList.class, Property.TRACK);
        // These public wrappers are distinct from immersive's setBackgroundDrawable/setBackgroundColor observers.
        for (Method method : new Method[] {
                View.class.getDeclaredMethod("setBackground", Drawable.class),
                View.class.getDeclaredMethod("setBackgroundResource", int.class) }) {
            feature.modify(method, call -> {
                Object result = call.proceed();
                if (writing == 0 && onMain() && active() && call.receiver() instanceof View view) {
                    State state = ownedState(view);
                    if (state != null && ownsWindow(view, state) && !MonetSurfaceHandoff.backgroundSuspended(view)) applyBackground(view, state);
                }
                return result;
            });
        }
        installTabSelectionObservation();
        main.post(feature.guard(() -> {
            try {
                Object current = launcherAccessor.invoke(null);
                if (current instanceof Activity activity && eligible(activity)) refreshPage(activity);
            } catch (ReflectiveOperationException failure) { feature.report(failure); }
        }));
    }

    private void installTabSelectionObservation() throws Exception {
        Class<?> tab = Class.forName("com.tencent.mm.ui.LauncherUIBottomTabView", false, application.getClassLoader());
        Method selected = tab.getDeclaredMethod("setTo", int.class);
        if (selected.getReturnType() != void.class || java.lang.reflect.Modifier.isStatic(selected.getModifiers()))
            throw new NoSuchMethodException("Native tab selection signature");
        feature.after(selected, call -> {
            if (!active() || !onMain() || !(call.argument(0) instanceof Integer index) || index < 0 || index > 3) return;
            // The native observation retains no receiver. Only previously admitted windows can be scheduled.
            for (Bars bars : windows) {
                Activity activity = bars.activity.get();
                if (activity != null && activity.getClass().getName().equals("com.tencent.mm.ui.LauncherUI"))
                    refreshPage(activity);
            }
        });
    }

    private void installSetter(Class<?> type, String name, Class<?> argument, Property property) throws Exception {
        feature.modify(type.getMethod(name, argument), call -> {
            if (writing != 0 || !onMain() || !active() || !(call.receiver() instanceof View view)) return call.proceed();
            State state = ownedState(view);
            if (state == null || !ownsWindow(view, state) || foreign(view)) return call.proceed();
            Object input = call.argument(0);
            ColorStateList original = input instanceof Integer value ? ColorStateList.valueOf(value)
                    : input instanceof ColorStateList value ? value : null;
            if (original == null) { state.changes.remove(property); return call.proceed(); }
            ColorStateList mapped = mapForView(original, use(view, state, property), palette(view), view);
            if (mapped == original) { state.changes.remove(property); return call.proceed(); }
            if (!reserve(state, state.changes.containsKey(property) ? 0 : COLOR_BYTES)) return call.proceed();
            call.argument(0, input instanceof Integer ? mapped.getDefaultColor() : mapped);
            writing++;
            Object result;
            try { result = call.proceed(); }
            finally { writing--; }
            ColorStateList applied = read(view, property);
            state.changes.put(property, new Change(original, applied));
            return result;
        });
    }

    private void refreshPage(Activity activity) {
        if (!active() || !onMain() || !eligible(activity)) return;
        View decor = activity.getWindow().getDecorView();
        enqueue(decor, activity, decor);
    }

    @Override public void refresh(View view) {
        if (!active() || !onMain()) return;
        // Only a known window or a known ancestor may provide an owner. DecorContext intentionally
        // wraps Application, and a child Context alone cannot authorize another window's subtree.
        View current = view;
        for (int depth = 0; current != null && depth <= MAX_DEPTH; depth++) {
            State state = ownedState(current);
            if (state != null) {
                enqueue(view, state.activity.get(), state.windowRoot.get());
                return;
            }
            current = current.getParent() instanceof View parent ? parent : null;
        }
        for (Bars bars : windows) {
            Activity activity = bars.activity.get();
            if (activity != null) {
                View decor = activity.getWindow().getDecorView();
                if (withinWindow(view, decor)) { enqueue(view, activity, decor); return; }
            }
        }
    }

    private void enqueue(View view, Activity activity, View windowRoot) {
        if (!active() || !onMain() || activity == null || windowRoot == null || !eligible(activity)
                || activity.getWindow().getDecorView() != windowRoot || !withinWindow(view, windowRoot)) return;
        for (Root root : roots) if (root.view.get() == view && root.activity.get() == activity) return;
        if (roots.size() >= MAX_ROOTS) { reportLimit(); return; }
        roots.addLast(new Root(view, activity, windowRoot));
        if (!framePending) {
            framePending = true;
            main.post(frame);
        }
    }

    private static boolean withinWindow(View view, View root) {
        for (int depth = 0; view != null && depth <= MAX_DEPTH; depth++) {
            if (view == root) return true;
            view = view.getParent() instanceof View parent ? parent : null;
        }
        return false;
    }

    private void drain() {
        framePending = false;
        if (!active()) return;
        try {
            int budget = NODES_PER_FRAME;
            while (budget-- > 0) {
                if (traversal.isEmpty()) {
                    traversing = null;
                    while (!roots.isEmpty()) {
                        Root candidate = roots.removeFirst();
                        View root = candidate.view.get(), windowRoot = candidate.windowRoot.get();
                        Activity activity = candidate.activity.get();
                        if (root == null || windowRoot == null || activity == null || !eligible(activity)
                                || activity.getWindow().getDecorView() != windowRoot || !withinWindow(root, windowRoot)) continue;
                        traversing = candidate;
                        visit++;
                        visited = 0;
                        traversal.push(new Node(root, 0));
                        applyBars(activity);
                        break;
                    }
                    if (traversing == null) break;
                }
                Node node = traversal.peek();
                Activity activity = traversing.activity.get();
                View windowRoot = traversing.windowRoot.get();
                if (activity == null || windowRoot == null || !eligible(activity)
                        || activity.getWindow().getDecorView() != windowRoot) { traversal.clear(); continue; }
                View view = node.view.get();
                if (view == null) { traversal.pop(); continue; }
                if (node.child == -1) {
                    if (++visited > MAX_TRAVERSAL || node.depth > MAX_DEPTH || !withinWindow(view, windowRoot) || foreign(view)) {
                        traversal.pop();
                        if (visited > MAX_TRAVERSAL) { traversal.clear(); reportLimit(); }
                        continue;
                    }
                    State state = bind(view, activity, windowRoot);
                    if (state != null) {
                        if (state.visit == visit) { traversal.pop(); continue; }
                        state.visit = visit;
                        apply(view, state);
                    }
                    // An unowned platform container must not discard eligible descendants.
                    node.child = 0;
                }
                if (view instanceof ViewGroup group && node.child < group.getChildCount()) {
                    View child = group.getChildAt(node.child++);
                    if (child != null) traversal.push(new Node(child, node.depth + 1));
                } else traversal.pop();
            }
        } catch (RuntimeException failure) {
            if (!traversal.isEmpty()) traversal.pop();
            feature.report(failure);
        }
        if (active() && (!roots.isEmpty() || !traversal.isEmpty())) {
            framePending = true;
            main.postDelayed(frame, 16);
        }
    }

    private State bind(View view, Activity activity, View windowRoot) {
        State state = ownedState(view);
        if (state != null) {
            if (state.activity.get() == activity && state.windowRoot.get() == windowRoot) return state;
            return null;
        }
        if (!eligible(activity) || !withinWindow(view, windowRoot)) return null;
        if (journal.size() >= MAX_VIEWS) prune();
        if (journal.size() >= MAX_VIEWS || retainedBytes + (long) STATE_BYTES > JOURNAL_BYTES) {
            reportLimit(); return null;
        }
        state = new State(this, view, activity, windowRoot);
        if (!reserve(state, 0)) return null;
        view.setTag(TAG, state);
        MonetSurfaceHandoff.bind(view, this);
        journal.add(state);
        return state;
    }

    private boolean ownsWindow(View view, State state) {
        Activity activity = state.activity.get();
        View root = state.windowRoot.get();
        return activity != null && root != null && eligible(activity)
                && activity.getWindow().getDecorView() == root && withinWindow(view, root);
    }

    private State ownedState(View view) {
        return view.getTag(TAG) instanceof State state && state.owner.get() == this ? state : null;
    }

    private void apply(View view, State state) {
        if (!active()) return;
        int properties = (view instanceof TextView ? 2 : 0) + (view instanceof ImageView ? 1 : 0)
                + (view instanceof CompoundButton ? 1 : 0) + (view instanceof ProgressBar ? 2 : 0)
                + (view instanceof SeekBar ? 1 : 0) + (view instanceof Switch ? 2 : 0);
        // Admit a whole foreground/background pair before touching either side of it.
        if (!reserveTotal(state, STATE_BYTES + properties * COLOR_BYTES + BACKGROUND_BYTES)) return;
        MonetPalette palette = palette(view);
        if (state.palette != null && state.palette != palette) restore(view, state);
        state.palette = palette;
        if (view instanceof TextView) {
            applyProperty(view, state, Property.TEXT, palette);
            applyProperty(view, state, Property.HINT, palette);
        }
        if (view instanceof ImageView image && image.getImageTintList() != null)
            applyProperty(view, state, Property.IMAGE, palette);
        if (view instanceof CompoundButton) applyProperty(view, state, Property.BUTTON, palette);
        if (view instanceof ProgressBar) {
            applyProperty(view, state, Property.PROGRESS, palette);
            applyProperty(view, state, Property.PROGRESS_BACKGROUND, palette);
        }
        if (view instanceof SeekBar || view instanceof Switch) applyProperty(view, state, Property.THUMB, palette);
        if (view instanceof Switch) applyProperty(view, state, Property.TRACK, palette);
        if (MonetSurfaceHandoff.bind(view, this)) applyBackground(view, state);
    }

    private void applyProperty(View view, State state, Property property, MonetPalette palette) {
        ColorStateList current = read(view, property);
        if (current == null) return;
        Change previous = state.changes.get(property);
        if (previous != null && current == previous.applied()) return;
        ColorStateList mapped = mapForView(current, use(view, state, property), palette, view);
        if (mapped == current) { state.changes.remove(property); return; }
        if (!reserve(state, state.changes.containsKey(property) ? 0 : COLOR_BYTES)) return;
        writing++;
        try {
            write(view, property, mapped);
            state.changes.put(property, new Change(current, read(view, property)));
        } finally { writing--; }
    }

    private ColorStateList mapForView(ColorStateList original, MonetColorPolicy.Use use, MonetPalette palette, View view) {
        int background = effectiveBackground(view, palette);
        // A bitmap/custom/translucent surface has no trustworthy contrast target.
        if ((background >>> 24) != 255) return original;
        ColorStateList mapped = map(original, use, palette);
        if (mapped == original) return original;
        try {
            int[] before = (int[]) stateColors.get(original), after = (int[]) stateColors.get(mapped);
            for (int i = 0; i < before.length; i++) {
                double oldContrast = MonetPalette.contrast(composite(before[i], background), background);
                double newContrast = MonetPalette.contrast(composite(after[i], background), background);
                if (newContrast < 4.5 && newContrast + 0.05 < oldContrast) return original;
            }
            return mapped;
        } catch (IllegalAccessException failure) { feature.report(failure); return original; }
    }

    private int effectiveBackground(View view, MonetPalette palette) {
        View current = view;
        for (int depth = 0; current != null && depth < 12; depth++) {
            if (MonetSurfaceHandoff.backgroundSuspended(current) || current.getBackgroundTintList() != null) return 0;
            Drawable drawable = current.getBackground();
            if (drawable != null) {
                if (drawable.getClass() != ColorDrawable.class && drawable.getClass() != GradientDrawable.class) return 0;
                int color = backgroundColor(drawable);
                if ((color >>> 24) == 255) return MonetColorPolicy.map(color, MonetColorPolicy.Use.BACKGROUND,
                        palette, surfaces, accents, text, bubbles);
                if (color != 0) return 0;
            }
            current = current.getParent() instanceof View parent ? parent : null;
        }
        return 0;
    }

    private static int composite(int foreground, int background) {
        int alpha = foreground >>> 24, inverse = 255 - alpha;
        int red = (((foreground >>> 16) & 255) * alpha + ((background >>> 16) & 255) * inverse + 127) / 255;
        int green = (((foreground >>> 8) & 255) * alpha + ((background >>> 8) & 255) * inverse + 127) / 255;
        int blue = ((foreground & 255) * alpha + (background & 255) * inverse + 127) / 255;
        return 0xff000000 | red << 16 | green << 8 | blue;
    }

    private ColorStateList map(ColorStateList original, MonetColorPolicy.Use use, MonetPalette palette) {
        try {
            int[] colors = (int[]) stateColors.get(original);
            int[][] states = (int[][]) stateSpecs.get(original);
            if (colors == null || states == null || colors.length != states.length
                    || colors.length > MAX_COLOR_STATES) return original;
            int entries = 0;
            for (int[] state : states) entries += state.length;
            if (entries > 64) return original;
            int[] mapped = null;
            for (int i = 0; i < colors.length; i++) {
                int next = MonetColorPolicy.map(colors[i], use, palette, surfaces, accents, text, bubbles);
                if (next != colors[i]) {
                    if (mapped == null) mapped = colors.clone();
                    mapped[i] = next;
                }
            }
            return mapped == null ? original : new ColorStateList(states, mapped);
        } catch (IllegalAccessException failure) {
            feature.report(failure);
            return original;
        }
    }

    private void applyBackground(View view, State state) {
        if (!text || (!surfaces && !accents && !bubbles) || foreign(view)
                || MonetSurfaceHandoff.backgroundSuspended(view)) return;
        Drawable original = view.getBackground();
        if (original == null || state.background != null && state.background.applied.get() == original) return;
        // Only immutable framework shape state is retained; bitmap/nine-patch/custom drawables are untouched.
        if (original.getClass() != ColorDrawable.class && original.getClass() != GradientDrawable.class) {
            state.background = null; return;
        }
        Drawable.ConstantState constant = original.getConstantState();
        if (constant == null || view.getBackgroundTintList() != null) return;
        Drawable copy = constant.newDrawable(view.getResources()).mutate();
        boolean changed = false;
        MonetPalette palette = palette(view);
        if (copy instanceof ColorDrawable color) {
            int mapped = MonetColorPolicy.map(color.getColor(), MonetColorPolicy.Use.BACKGROUND,
                    palette, surfaces, accents, text, bubbles);
            if (mapped != color.getColor()) { color.setColor(mapped); changed = true; }
        } else if (copy instanceof GradientDrawable gradient) {
            ColorStateList fill = gradient.getColor();
            if (fill != null) {
                ColorStateList mapped = map(fill, MonetColorPolicy.Use.BACKGROUND, palette);
                if (mapped != fill) { gradient.setColor(mapped); changed = true; }
            }
        }
        if (!changed) { state.background = null; return; }
        if (!reserve(state, state.background == null ? BACKGROUND_BYTES : 0)) return;
        int left = view.getPaddingLeft(), top = view.getPaddingTop(), right = view.getPaddingRight(), bottom = view.getPaddingBottom();
        writing++;
        try {
            view.setBackground(copy);
            view.setPadding(left, top, right, bottom);
            // A foreign owner may have reasserted its own background during the native setter.
            state.background = view.getBackground() == copy ? new Background(constant, copy, backgroundColor(original)) : null;
        } finally { writing--; }
    }

    @Override public void releaseBackground(View view) {
        State state = ownedState(view);
        if (state == null || state.background == null) return;
        Background background = state.background;
        if (view.getBackground() == background.applied.get()) {
            writing++;
            try {
                int l = view.getPaddingLeft(), t = view.getPaddingTop(), r = view.getPaddingRight(), b = view.getPaddingBottom();
                view.setBackground(background.original.newDrawable(view.getResources()));
                view.setPadding(l, t, r, b);
            } finally { writing--; }
        }
        state.background = null;
    }

    private void applyBars(Activity activity) {
        Bars bars = null;
        for (Bars candidate : windows) if (candidate.activity.get() == activity) bars = candidate;
        if (bars == null) {
            windows.removeIf(candidate -> candidate.activity.get() == null);
            if (windows.size() >= 16) { reportLimit(); return; }
            bars = new Bars(activity);
            windows.add(bars);
        }
        if (!systemBars || MonetSurfaceHandoff.barsSuspended(activity.getWindow().getDecorView())) return;
        MonetPalette palette = palette(activity.getWindow().getDecorView());
        if (bars.applied && bars.palette == palette) return;
        if (bars.applied) releaseBars(activity);
        bars.status = activity.getWindow().getStatusBarColor();
        bars.navigation = activity.getWindow().getNavigationBarColor();
        bars.palette = palette;
        int lightMask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        View decor = activity.getWindow().getDecorView();
        bars.originalLightFlags = decor.getSystemUiVisibility() & lightMask;
        bars.appliedLightFlags = palette.isDark() ? 0 : lightMask;
        bars.appliedStatus = bars.status == 0 ? 0 : palette.color(Role.STATUS_BAR);
        bars.appliedNavigation = bars.navigation == 0 ? 0 : palette.color(Role.NAVIGATION_BAR);
        bars.applied = true; // Mark the captured baseline before the first fallible native write.
        activity.getWindow().setStatusBarColor(bars.appliedStatus);
        activity.getWindow().setNavigationBarColor(bars.appliedNavigation);
        // Transparent bars keep the host's icon policy because their real content is outside this owner.
        int mask = (bars.appliedStatus == 0 ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)
                | (bars.appliedNavigation == 0 ? 0 : View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        bars.appliedLightFlags = (bars.originalLightFlags & ~mask) | (bars.appliedLightFlags & mask);
        decor.setSystemUiVisibility((decor.getSystemUiVisibility() & ~lightMask) | bars.appliedLightFlags);
        bars.applied = true;
    }

    @Override public void releaseBars(Activity activity) {
        for (Bars bars : windows) {
            if (bars.activity.get() != activity || !bars.applied) continue;
            RuntimeException failure = null;
            try {
                if (activity.getWindow().getStatusBarColor() == bars.appliedStatus)
                    activity.getWindow().setStatusBarColor(bars.status);
            } catch (RuntimeException error) { failure = error; }
            try {
                if (activity.getWindow().getNavigationBarColor() == bars.appliedNavigation)
                    activity.getWindow().setNavigationBarColor(bars.navigation);
            } catch (RuntimeException error) {
                if (failure == null) failure = error; else failure.addSuppressed(error);
            }
            try {
                View decor = activity.getWindow().getDecorView();
                int mask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                if ((decor.getSystemUiVisibility() & mask) == bars.appliedLightFlags)
                    decor.setSystemUiVisibility((decor.getSystemUiVisibility() & ~mask) | bars.originalLightFlags);
            } catch (RuntimeException error) {
                if (failure == null) failure = error; else failure.addSuppressed(error);
            }
            if (failure != null) throw failure;
            bars.applied = false;
        }
    }

    private MonetPalette palette(View view) {
        boolean night = (view.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        return mode.equals("DARK") || mode.equals("AUTO") && night ? dark : light;
    }

    private MonetPalette resolvePalette(boolean night) {
        if (!source.equals("SYSTEM") || Build.VERSION.SDK_INT < 31) return MonetPalette.custom(seed, night);
        EnumMap<Role, Integer> resolved = new EnumMap<>(Role.class);
        for (Role role : Role.values()) {
            String name = MonetPalette.systemColorName(role, night);
            if (name == null) continue;
            int id = application.getResources().getIdentifier(name, "color", "android");
            if (id != 0) resolved.put(role, application.getResources().getColor(id, application.getTheme()));
        }
        return resolved.containsKey(Role.PRIMARY) && resolved.containsKey(Role.SURFACE)
                ? MonetPalette.fromSystem(night, resolved) : MonetPalette.custom(seed, night);
    }

    private void requestPalette() {
        if (!active() || !source.equals(MonetSettings.SYSTEM) || Build.VERSION.SDK_INT < 31
                || !palettePending.compareAndSet(false, true)) return;
        try {
            feature.submit(() -> {
                try {
                    MonetPalette nextLight = resolvePalette(false), nextDark = resolvePalette(true);
                    boolean changed = !same(light, nextLight) || !same(dark, nextDark);
                    if (!active() || !changed) return;
                    light = nextLight;
                    dark = nextDark;
                    main.post(feature.guard(() -> {
                        for (Bars bars : windows) {
                            Activity activity = bars.activity.get();
                            if (activity != null && !activity.isFinishing()) refreshPage(activity);
                        }
                    }));
                } finally { palettePending.set(false); }
            });
        } catch (RejectedExecutionException failure) {
            palettePending.set(false);
            feature.report(failure);
        }
    }

    private static boolean same(MonetPalette a, MonetPalette b) {
        for (Role role : Role.values()) if (a.color(role) != b.color(role)) return false;
        return true;
    }

    private MonetColorPolicy.Use use(View view, State state, Property property) {
        if (property == Property.HINT) return MonetColorPolicy.Use.HINT;
        if (property != Property.TEXT) return MonetColorPolicy.Use.ACCENT;
        int color = state.background != null && state.background.applied.get() == view.getBackground()
                ? state.background.nativeColor : backgroundColor(view.getBackground());
        int rgb = color & 0xffffff;
        if (accents && (rgb == 0x07c160 || rgb == 0x06ae56 || rgb == 0x1aad19 || rgb == 0x1aad16))
            return MonetColorPolicy.Use.TEXT_ON_PRIMARY;
        if (bubbles && (rgb == 0x95ec69 || rgb == 0x97ec6a || rgb == 0xa9e97a || rgb == 0x98e165))
            return MonetColorPolicy.Use.TEXT_ON_OUTGOING;
        return MonetColorPolicy.Use.TEXT;
    }

    private static int backgroundColor(Drawable drawable) {
        if (drawable instanceof ColorDrawable color) return color.getColor();
        if (drawable instanceof GradientDrawable gradient && gradient.getColor() != null)
            return gradient.getColor().getDefaultColor();
        return 0;
    }

    private static ColorStateList read(View view, Property property) {
        return switch (property) {
            case TEXT -> ((TextView) view).getTextColors();
            case HINT -> ((TextView) view).getHintTextColors();
            case IMAGE -> ((ImageView) view).getImageTintList();
            case BUTTON -> ((CompoundButton) view).getButtonTintList();
            case PROGRESS -> ((ProgressBar) view).getProgressTintList();
            case PROGRESS_BACKGROUND -> ((ProgressBar) view).getProgressBackgroundTintList();
            case THUMB -> view instanceof SeekBar seek ? seek.getThumbTintList() : ((Switch) view).getThumbTintList();
            case TRACK -> ((Switch) view).getTrackTintList();
        };
    }

    private static void write(View view, Property property, ColorStateList value) {
        switch (property) {
            case TEXT -> ((TextView) view).setTextColor(value);
            case HINT -> ((TextView) view).setHintTextColor(value);
            case IMAGE -> ((ImageView) view).setImageTintList(value);
            case BUTTON -> ((CompoundButton) view).setButtonTintList(value);
            case PROGRESS -> ((ProgressBar) view).setProgressTintList(value);
            case PROGRESS_BACKGROUND -> ((ProgressBar) view).setProgressBackgroundTintList(value);
            case THUMB -> { if (view instanceof SeekBar seek) seek.setThumbTintList(value); else ((Switch) view).setThumbTintList(value); }
            case TRACK -> ((Switch) view).setTrackTintList(value);
        }
    }

    private boolean foreign(View view) {
        View current = view;
        for (int depth = 0; current != null && depth < MAX_DEPTH; depth++) {
            String name = current.getClass().getName();
            if (name.startsWith("com.nice.") || name.startsWith("android.webkit.") || name.contains("ComposeView")
                    || name.contains("AppBrand") || name.contains("WebView") || current instanceof android.view.SurfaceView
                    || current instanceof android.view.TextureView || MonetColorPolicy.excludedPage(name)
                    || current instanceof com.nice.mm.runtime.host.groupbar.GroupBarSurface.Root
                    || current instanceof com.nice.mm.runtime.host.home.HomeExtensionSurface.Root
                    || current instanceof com.nice.mm.runtime.host.sidepanel.PanelSurface.Root) return true;
            current = current.getParent() instanceof View parent ? parent : null;
        }
        return current != null;
    }

    private boolean eligible(Activity activity) {
        return activity.getApplication() == application && activity.getClass().getName().startsWith("com.tencent.mm.")
                && !activity.isDestroyed() && !activity.isFinishing()
                && !MonetColorPolicy.excludedPage(activity.getClass().getName());
    }

    private boolean reserve(State state, int bytes) {
        int required = STATE_BYTES + state.changes.size() * COLOR_BYTES
                + (state.background == null ? 0 : BACKGROUND_BYTES) + bytes;
        return reserveTotal(state, required);
    }

    private boolean reserveTotal(State state, int required) {
        int delta = required - state.weight;
        if (delta <= 0) return true; // High-water billing prevents a retained value escaping a later restore failure.
        if (retainedBytes + (long) delta > JOURNAL_BYTES) { reportLimit(); return false; }
        Object charge = new Object();
        try { journalBudget.put(charge, Boolean.TRUE, delta); }
        catch (Exception failure) { reportLimit(); return false; }
        state.charges.add(charge);
        retainedBytes += delta;
        state.weight = required;
        return true;
    }

    private void prune() {
        journal.removeIf(state -> {
            if (state.view.get() != null) return false;
            for (Object charge : state.charges) {
                try { journalBudget.remove(charge); }
                catch (Exception failure) { feature.report(failure); }
            }
            retainedBytes -= state.weight;
            return true;
        });
        windows.removeIf(bars -> bars.activity.get() == null);
    }

    private void forget(Activity activity) {
        roots.removeIf(root -> root.activity.get() == activity);
        if (traversing != null && traversing.activity.get() == activity) { traversal.clear(); traversing = null; }
        RuntimeException failure = null;
        for (State state : journal) {
            View view = state.view.get();
            if (view != null && state.activity.get() == activity) {
                // A failed restore retains its journal entry, but no callback may apply new colors to this window.
                state.activity.clear();
                try {
                    restore(view, state);
                    view.setTag(TAG, null);
                    MonetSurfaceHandoff.unbind(view, this);
                    state.view.clear();
                } catch (RuntimeException error) {
                    if (failure == null) failure = error; else failure.addSuppressed(error);
                }
            }
        }
        windows.removeIf(bars -> bars.activity.get() == null || bars.activity.get() == activity);
        prune();
        if (failure != null) feature.report(failure);
    }

    private void restore(View view, State state) {
        RuntimeException failure = null;
        writing++;
        try {
            var iterator = state.changes.entrySet().iterator();
            while (iterator.hasNext()) {
                var entry = iterator.next();
                try {
                    if (read(view, entry.getKey()) == entry.getValue().applied())
                        write(view, entry.getKey(), entry.getValue().original());
                    iterator.remove();
                } catch (RuntimeException error) {
                    if (failure == null) failure = error;
                    else failure.addSuppressed(error);
                }
            }
            try { releaseBackground(view); }
            catch (RuntimeException error) {
                if (failure == null) failure = error;
                else failure.addSuppressed(error);
            }
        } finally { writing--; }
        if (failure != null) throw failure;
    }

    private void reportLimit() {
        if (!limitReported) {
            limitReported = true;
            feature.report(new RejectedExecutionException("Monet native UI capacity"));
        }
    }

    private static boolean onMain() { return Looper.myLooper() == Looper.getMainLooper(); }

    @Override public void close() {
        closed = true;
        main.removeCallbacksAndMessages(null);
        if (cleaned) return;
        Throwable previous = cleanupFailure;
        cleanupFailure = null;
        if (onMain()) drainCleanup(); else main.post(cleanupFrame);
        if (previous != null) throw new IllegalStateException("Monet UI cleanup incomplete", previous);
    }

    private void drainCleanup() {
        roots.clear();
        traversal.clear();
        traversing = null;
        int remaining = NODES_PER_FRAME;
        while (cleanupIndex < journal.size() && remaining-- > 0) {
            State state = journal.get(cleanupIndex++);
            View view = state.view.get();
            if (view == null || view.getTag(TAG) != state) continue;
            try {
                restore(view, state);
                view.setTag(TAG, null);
                MonetSurfaceHandoff.unbind(view, this);
            } catch (RuntimeException failure) {
                cleanupFailure = failure;
                // Keep this state, but allow independent views/properties to release in the same pass.
            }
        }
        if (cleanupIndex < journal.size()) { main.postDelayed(cleanupFrame, 16); return; }
        for (Bars bars : windows) {
            Activity activity = bars.activity.get();
            if (activity == null) continue;
            try { releaseBars(activity); }
            catch (RuntimeException failure) { cleanupFailure = failure; }
        }
        cleanupIndex = 0;
        if (cleanupFailure != null) return; // No idle retry loop; the next control event retries retained state.
        journal.clear();
        retainedBytes = 0;
        windows.clear();
        cleaned = true;
    }

    @Override public boolean cleanupComplete() { return cleaned; }
}
