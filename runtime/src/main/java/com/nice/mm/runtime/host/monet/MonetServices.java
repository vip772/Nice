package com.nice.mm.runtime.host.monet;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentCallbacks;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.ColorFilter;
import android.graphics.NinePatch;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableContainer.DrawableContainerState;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.NinePatchDrawable;
import android.graphics.drawable.StateListDrawable;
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
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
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
    private static final int STATE_BYTES = 1024;
    private static final int NATIVE_BYTES = 128;
    private static final int BACKGROUND_BYTES = 1024;
    private static final int MAX_COLOR_STATES = 16;
    private static final int MAX_SELECTOR_STATES = 4;
    private static final int CHAT_LAYOUT_ROOT_ID = 0x7f0a0f67;
    private static final int CHAT_BACKGROUND_ID = 0x7f0a0f66;
    private static final int CHAT_BACKGROUND_MASK_ID = 0x7f0a0867;

    private enum Property { TEXT, HINT, NEAT_TEXT, IMAGE, BUTTON, PROGRESS, PROGRESS_BACKGROUND, THUMB, TRACK }
    private enum NativeColor { SWITCH_OFF, SWITCH_ON, SWITCH_KNOB, ICON, TAB_SELECTED, TAB_UNSELECTED }
    private record Change(ColorStateList original, ColorStateList applied) { }
    private record NativeChange(int original, int applied) { }
    private static final class Background {
        final Drawable.ConstantState original;
        final WeakReference<Drawable> applied;
        final int nativeColor;
        final Role surfaceRole;
        final int appliedColor;
        Background(Drawable.ConstantState original, Drawable applied, int nativeColor, Role surfaceRole) {
            this.original = original;
            this.applied = new WeakReference<>(applied);
            this.nativeColor = nativeColor;
            this.surfaceRole = surfaceRole;
            this.appliedColor = backgroundColor(applied);
        }
    }
    private static final class NativeSnapshot {
        final IdentityHashMap<Field, Object> originalFilters = new IdentityHashMap<>(2);
        final IdentityHashMap<Field, Object> appliedFilters = new IdentityHashMap<>(2);
        final EnumMap<NativeColor, Object> charges = new EnumMap<>(NativeColor.class);
        final EnumMap<NativeColor, NativeChange> changes = new EnumMap<>(NativeColor.class);
    }

    private static NativeSnapshot nativeState(State state) {
        if (state.nativeColors == null) state.nativeColors = new NativeSnapshot();
        return state.nativeColors;
    }

    private static final class State {
        final WeakReference<MonetServices> owner;
        final WeakReference<View> view;
        final WeakReference<Activity> activity;
        final WeakReference<View> windowRoot;
        final EnumMap<Property, Change> changes = new EnumMap<>(Property.class);
        final EnumMap<Property, Object> colorCharges = new EnumMap<>(Property.class);
        final HashMap<Object, Integer> weights = new HashMap<>();
        NativeSnapshot nativeColors;
        Object entryCharge, backgroundCharge;
        Background background;
        Background chatImage;
        Object chatImageCharge;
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
    private final Field stateSpecs, stateColors, neatTextColors;
    private final Method launcherAccessor;
    private final Class<?> switchType, iconType, neatType, tabIconType;
    private final Field switchOff, switchOn, switchKnob, tabSelectedPaint, tabUnselectedPaint;
    private final Method switchOffSetter, iconColorSetter, iconColorGetter, neatColorSetter, tabIconInit, neatRefresh, neatWrapped;
    private final Field ninePatch;
    private volatile Map<Object, Role> trustedBackgrounds;
    private volatile int hostMode;
    private final Method chatFallback, actionBarColor;
    private final boolean surfaces, accents, text, bubbles, systemBars;
    private final String source, mode;
    private final int seed;
    private final AtomicBoolean palettePending = new AtomicBoolean();
    private volatile MonetPalette light, dark;
    private volatile boolean closed, cleaned;
    private boolean framePending, limitReported;
    private int writing, visit, visited, cleanupIndex, retainedBytes;
    private int capacityPrunedAtVisit = Integer.MIN_VALUE;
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
        switchType = Class.forName("com.tencent.mm.ui.widget.MMSwitchBtn", false, application.getClassLoader());
        iconType = Class.forName("com.tencent.mm.ui.widget.imageview.WeImageView", false, application.getClassLoader());
        neatType = Class.forName("com.tencent.neattextview.textview.view.NeatTextView", false, application.getClassLoader());
        tabIconType = Class.forName("com.tencent.mm.ui.TabIconView", false, application.getClassLoader());
        neatTextColors = field(neatType, "i");
        neatRefresh = neatType.getDeclaredMethod("m");
        neatWrapped = neatType.getMethod("getWrappedTextView");
        switchOff = field(switchType, "B"); switchOn = field(switchType, "C"); switchKnob = field(switchType, "D");
        tabSelectedPaint = field(tabIconType, "m"); tabUnselectedPaint = field(tabIconType, "n");
        switchOffSetter = switchType.getDeclaredMethod("setOffColor", int.class);
        iconColorSetter = iconType.getMethod("setIconColor", int.class);
        iconColorGetter = iconType.getMethod("getIconColor");
        neatColorSetter = neatType.getMethod("setTextColor", int.class);
        tabIconInit = tabIconType.getDeclaredMethod("a", int.class, int.class, int.class, boolean.class);
        if (!View.class.isAssignableFrom(switchType) || !ImageView.class.isAssignableFrom(iconType)
                || !View.class.isAssignableFrom(neatType) || !ImageView.class.isAssignableFrom(tabIconType)
                || switchOff.getType() != int.class || switchOn.getType() != int.class || switchKnob.getType() != int.class
                || neatTextColors.getType() != ColorStateList.class || tabSelectedPaint.getType() != Paint.class
                || tabUnselectedPaint.getType() != Paint.class || iconColorGetter.getReturnType() != int.class)
            throw new NoSuchFieldException("3180 native color field contract");
        for (Method method : new Method[]{switchOffSetter, iconColorSetter, neatColorSetter, tabIconInit, neatRefresh})
            if (method.getReturnType() != void.class || java.lang.reflect.Modifier.isStatic(method.getModifiers()))
                throw new NoSuchMethodException("3180 native color method contract");
        Class<?> chat = Class.forName("com.tencent.mm.ui.chatting.component.v2", false, application.getClassLoader());
        chatFallback = chat.getDeclaredMethod("A0", int.class);
        Class<?> activity = Class.forName("com.tencent.mm.ui.MMActivity", false, application.getClassLoader());
        actionBarColor = activity.getMethod("setActionbarColor", int.class);
        ninePatch = resolveNinePatchField();
        trustedBackgrounds = loadTrustedBackgrounds();
        hostMode = application.getResources().getConfiguration().uiMode;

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
                if (state != null && !foreign(parent) && !foreign(child) && ownsWindow(parent,state)) {
                    State added=bind(child,state.activity.get(),state.windowRoot.get());
                    if(added!=null)apply(child,added);
                    if(child instanceof ViewGroup)enqueue(child,state.activity.get(),state.windowRoot.get());
                }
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
        installNativeControlHooks();
        main.post(feature.guard(() -> {
            try {
                Object current = launcherAccessor.invoke(null);
                if (current instanceof Activity activity && eligible(activity)) refreshPage(activity);
            } catch (ReflectiveOperationException failure) { feature.report(failure); }
        }));
    }

    private void installNativeControlHooks() throws Exception {
        feature.modify(switchOffSetter, call -> {
            if (writing != 0 || !onMain() || !active() || !(call.receiver() instanceof View view)) return call.proceed();
            State state = ownedState(view);
            if (state == null || !ownsWindow(view, state) || foreign(view)) return call.proceed();
            int original = (Integer) call.argument(0);
            int mapped = accents ? palette(view).color(Role.OUTLINE) : original;
            if (mapped != original && !chargeNative(state, NativeColor.SWITCH_OFF)) return call.proceed();
            if (mapped != original) call.argument(0, mapped);
            Object result = call.proceed();
            if (mapped != original) nativeState(state).changes.put(NativeColor.SWITCH_OFF, new NativeChange(original, mapped));
            else discardNative(state, NativeColor.SWITCH_OFF);
            return result;
        });
        feature.modify(switchType.getDeclaredMethod("setEnabled", boolean.class), call -> {
            Object result = call.proceed();
            if (writing == 0 && onMain() && active() && call.receiver() instanceof View view) {
                State state = ownedState(view);
                if (state != null && ownsWindow(view, state) && !foreign(view)) applyNative(view, state, palette(view));
            }
            return result;
        });
        feature.modify(iconColorSetter, call -> {
            if (writing != 0 || !onMain() || !active() || !(call.receiver() instanceof ImageView view)) return call.proceed();
            State state = ownedState(view);
            if (state == null || !ownsWindow(view, state) || foreign(view)) return call.proceed();
            int original = (Integer) call.argument(0);
            int mapped = rasterImage(view) ? original : mapNativeColor(original, MonetColorPolicy.Use.ACCENT, palette(view));
            if (mapped != original && !chargeNative(state, NativeColor.ICON)) return call.proceed();
            if (mapped != original) call.argument(0, mapped);
            Object result = call.proceed();
            if (mapped != original) nativeState(state).changes.put(NativeColor.ICON, new NativeChange(original, mapped));
            else discardNative(state, NativeColor.ICON);
            return result;
        });
        feature.modify(neatColorSetter, call -> {
            if (writing != 0 || !onMain() || !active() || !(call.receiver() instanceof View view)) return call.proceed();
            State state = ownedState(view);
            if (state == null || !ownsWindow(view, state) || foreign(view)) return call.proceed();
            ColorStateList original = ColorStateList.valueOf((Integer) call.argument(0));
            ColorStateList mapped = mapForView(original, use(view, state, Property.NEAT_TEXT), palette(view), view);
            if (mapped == original || !chargeColor(state, Property.NEAT_TEXT, mapped)) {
                Object result = call.proceed();
                state.changes.remove(Property.NEAT_TEXT); releaseColorCharge(state, Property.NEAT_TEXT);
                return result;
            }
            call.argument(0, mapped.getDefaultColor());
            writing++;
            Object result;
            try { result = call.proceed(); } finally { writing--; }
            state.changes.put(Property.NEAT_TEXT, new Change(original, (ColorStateList) neatTextColors.get(view)));
            return result;
        });
        feature.modify(tabIconInit, call -> {
            Object result = call.proceed();
            if (writing == 0 && onMain() && active() && call.receiver() instanceof View view) {
                State state = ownedState(view);
                if (state != null && ownsWindow(view, state) && !foreign(view)) applyNative(view, state, palette(view));
            }
            return result;
        });
        // No generic View background/Drawable or Canvas hook: those collide with immersive or media.
        feature.after(chatFallback, call -> { if (active() && onMain()) refreshKnownWindows(); });
        feature.after(actionBarColor, call -> {
            if (active() && onMain() && call.receiver() instanceof Activity activity && eligible(activity)) refreshPage(activity);
        });
    }

    private void refreshKnownWindows() {
        for (Bars window : windows) {
            Activity activity = window.activity.get();
            if (activity != null && eligible(activity)) refreshPage(activity);
        }
    }

    private int mapNativeColor(int color, MonetColorPolicy.Use use, MonetPalette palette) {
        return MonetColorPolicy.map(color, use, palette, surfaces, accents, text, bubbles);
    }

    private boolean chargeNative(State state, NativeColor key) {
        if (nativeState(state).charges.containsKey(key)) return true;
        Object charge = charge(state, NATIVE_BYTES);
        if (charge == null) return false;
        nativeState(state).charges.put(key, charge);
        return true;
    }

    private void discardNative(State state, NativeColor key) {
        nativeState(state).changes.remove(key);
        releaseCharge(state, nativeState(state).charges.remove(key));
    }

    private void nativeInteger(View view, State state, NativeColor key, Field field, int desired) throws ReflectiveOperationException {
        int current = field.getInt(view);
        NativeChange previous = nativeState(state).changes.get(key);
        if (previous != null && previous.applied() == current) return;
        if (current == desired) { discardNative(state, key); return; }
        if (!chargeNative(state, key)) return;
        field.setInt(view, desired);
        nativeState(state).changes.put(key, new NativeChange(current, desired));
        view.invalidate();
    }

    private void applyNative(View view, State state, MonetPalette palette) {
        try {
            if (switchType.isInstance(view) && accents) {
                nativeInteger(view, state, NativeColor.SWITCH_OFF, switchOff, palette.color(Role.OUTLINE));
                nativeInteger(view, state, NativeColor.SWITCH_ON, switchOn, palette.color(Role.PRIMARY));
                nativeInteger(view, state, NativeColor.SWITCH_KNOB, switchKnob, palette.color(Role.ON_PRIMARY));
            }
            if (iconType.isInstance(view)) applyIconColor((ImageView) view, state, palette);
            if (tabIconType.isInstance(view)) {
                recolorTabPaint(view, state, tabSelectedPaint, NativeColor.TAB_SELECTED, accents ? palette.color(Role.PRIMARY) : null);
                recolorTabPaint(view, state, tabUnselectedPaint, NativeColor.TAB_UNSELECTED, text ? palette.color(Role.ON_SURFACE_VARIANT) : null);
            }
        } catch (ReflectiveOperationException failure) { throw new IllegalStateException("Native color contract", failure); }
    }

    private static boolean rasterImage(ImageView view) {
        Drawable drawable = view.getDrawable();
        return drawable instanceof BitmapDrawable || drawable instanceof NinePatchDrawable;
    }

    private void applyIconColor(ImageView view, State state, MonetPalette palette) throws ReflectiveOperationException {
        NativeChange previous = state.nativeColors == null ? null : state.nativeColors.changes.get(NativeColor.ICON);
        boolean raster = rasterImage(view);
        if (raster && previous == null) return;
        int current = (Integer) iconColorGetter.invoke(view);
        if (raster) {
            if (current == previous.applied()) writeIconColor(view, previous.original());
            discardNative(state, NativeColor.ICON);
            return;
        }
        if (previous != null && current == previous.applied()) return;
        int mapped = mapNativeColor(current, MonetColorPolicy.Use.ACCENT, palette);
        if (mapped != current && chargeNative(state, NativeColor.ICON)) {
            writeIconColor(view, mapped);
            nativeState(state).changes.put(NativeColor.ICON, new NativeChange(current, mapped));
        } else if (previous != null && mapped == current) {
            discardNative(state, NativeColor.ICON);
        }
    }

    private void writeIconColor(View view, int color) throws ReflectiveOperationException {
        writing++;
        try { iconColorSetter.invoke(view, color); }
        finally { writing--; }
    }

    private void recolorTabPaint(View view, State state, Field field, NativeColor key, Integer color) throws IllegalAccessException {
        if (color == null) return;
        Paint paint = (Paint) field.get(view);
        if (paint == null) return;
        ColorFilter current = paint.getColorFilter();
        if (nativeState(state).appliedFilters.get(field) == current && nativeState(state).appliedFilters.containsKey(field)) return;
        if (!chargeNative(state, key)) return;
        ColorFilter applied = new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_ATOP);
        nativeState(state).originalFilters.put(field, current);
        nativeState(state).appliedFilters.put(field, applied);
        paint.setColorFilter(applied);
        view.invalidate();
    }

    private void restoreNative(View view, State state) {
        if (state.nativeColors == null) return;
        RuntimeException failure = null;
        for (NativeColor key : List.copyOf(nativeState(state).charges.keySet())) {
            try {
                if (key == NativeColor.TAB_SELECTED || key == NativeColor.TAB_UNSELECTED) {
                    Field field = key == NativeColor.TAB_SELECTED ? tabSelectedPaint : tabUnselectedPaint;
                    Paint paint = (Paint) field.get(view);
                    if (paint != null && nativeState(state).appliedFilters.containsKey(field) && paint.getColorFilter() == nativeState(state).appliedFilters.get(field))
                        paint.setColorFilter((ColorFilter) nativeState(state).originalFilters.get(field));
                    nativeState(state).originalFilters.remove(field); nativeState(state).appliedFilters.remove(field);
                } else {
                    NativeChange change = nativeState(state).changes.get(key);
                    if (change != null && key == NativeColor.ICON) {
                        if ((Integer) iconColorGetter.invoke(view) == change.applied()) iconColorSetter.invoke(view, change.original());
                    } else if (change != null) {
                        Field field = key == NativeColor.SWITCH_OFF ? switchOff : key == NativeColor.SWITCH_ON ? switchOn : switchKnob;
                        if (field.getInt(view) == change.applied()) field.setInt(view, change.original());
                    }
                }
                discardNative(state, key);
            } catch (ReflectiveOperationException | RuntimeException error) {
                if (failure == null) failure = new IllegalStateException("Native color restore", error);
                else failure.addSuppressed(error);
            }
        }
        view.invalidate();
        if (failure != null) throw failure;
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
            if (original == null) { Object result = call.proceed(); state.changes.remove(property); releaseColorCharge(state, property); return result; }
            ColorStateList mapped = mapForView(original, use(view, state, property), palette(view), view);
            if (mapped == original) { Object result = call.proceed(); state.changes.remove(property); releaseColorCharge(state, property); return result; }
            if (state.colorCharges.get(property) == null && !chargeColor(state, property, mapped)) return call.proceed();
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
        prune();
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
        for (Root root : roots) {
            View queued = root.view.get();
            if (queued != null && root.activity.get() == activity && withinWindow(view, queued)) return;
        }
        roots.removeIf(root -> root.view.get() == null || root.activity.get() == null);
        if (roots.size() >= MAX_ROOTS) {
            // A burst of native row containers must not lose its tail. Collapse this window's
            // pending roots into one finite full-window pass instead of raising the queue bound.
            roots.removeIf(root -> root.activity.get() == activity);
            if (roots.size() >= MAX_ROOTS) { reportLimit(); return; }
            view = windowRoot;
        }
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
            // Recycled native rows may move to another admitted window. Retire only our own old writes.
            restore(view, state);
            view.setTag(TAG, null);
            MonetSurfaceHandoff.unbind(view, this);
            state.view.clear();
            prune();
        }
        if (!eligible(activity) || !withinWindow(view, windowRoot)) return null;
        if (journal.size() >= MAX_VIEWS && capacityPrunedAtVisit != visit) {
            capacityPrunedAtVisit = visit;
            prune();
        }
        if (journal.size() >= MAX_VIEWS || retainedBytes + (long) STATE_BYTES > JOURNAL_BYTES) {
            reportLimit(); return null;
        }
        state = new State(this, view, activity, windowRoot);
        if (!chargeEntry(state)) return null;
        view.setTag(TAG, state);
        MonetSurfaceHandoff.bind(view, this);
        journal.add(state);
        return state;
    }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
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
        MonetPalette palette = palette(view);
        if (state.palette != null && state.palette != palette) restore(view, state);
        state.palette = palette;
        if (MonetSurfaceHandoff.bind(view, this)) applyBackground(view, state);
        applyChatImage(view, state, palette);
        applyNative(view, state, palette);
        if (neatType.isInstance(view)) applyProperty(view, state, Property.NEAT_TEXT, palette);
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
    }

    private void applyProperty(View view, State state, Property property, MonetPalette palette) {
        ColorStateList current = read(view, property);
        if (current == null) return;
        Change previous = state.changes.get(property);
        if (previous != null && current == previous.applied()) return;
        ColorStateList mapped = mapForView(current, use(view, state, property), palette, view);
        if (mapped == current) { state.changes.remove(property); releaseColorCharge(state, property); return; }
        if (state.colorCharges.get(property) == null && !chargeColor(state, property, mapped)) return;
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
        View current=view;
        for(int depth=0;current!=null && depth<12;depth++) {
            if(MonetSurfaceHandoff.backgroundSuspended(current) || current.getBackgroundTintList()!=null)return 0;
            State state=ownedState(current);
            if(state!=null && state.background!=null && state.background.applied.get()==current.getBackground()
                    && state.background.surfaceRole!=null)return palette.color(state.background.surfaceRole);
            Drawable drawable=current.getBackground();
            if(drawable!=null) {
                Drawable leaf=drawable instanceof StateListDrawable ? drawable.getCurrent() : drawable;
                if(leaf.getClass()!=ColorDrawable.class && leaf.getClass()!=GradientDrawable.class)return 0;
                int color=backgroundColor(leaf);
                if((color>>>24)==255)return color;
                if(color!=0)return 0;
            }
            current=current.getParent() instanceof View parent?parent:null;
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
        if (!text || (!surfaces && !accents && !bubbles) || foreign(view) || MonetSurfaceHandoff.backgroundSuspended(view)) return;
        Drawable original = view.getBackground();
        if (state.background != null) {
            if (backgroundStillOwned(original, state.background)) return;
            releaseBackground(view);
        }
        if (original == null) return;
        Drawable.ConstantState constant = original.getConstantState();
        if (constant == null || view.getBackgroundTintList() != null || original.getColorFilter() != null) return;
        Role role = trustedRole(original, trustedBackgrounds);
        if ((role == Role.BUBBLE_INCOMING || role == Role.BUBBLE_OUTGOING) && (!bubbles || !inChat(view))) return;
        if (role == Role.SURFACE && !surfaces) return;
        if (role == null && !safeShape(original, 0)) return;
        Drawable copy = constant.newDrawable(view.getResources()).mutate();
        MonetPalette palette = palette(view);
        if (role != null) copy.setTintList(ColorStateList.valueOf(palette.color(role)));
        else if (!recolorShape(copy, palette, 0)) return;
        if (!chargeBackground(state)) return;
        if (view instanceof TextView && (!chargeColor(state, Property.TEXT, ((TextView)view).getTextColors())
                || !chargeColor(state, Property.HINT, ((TextView)view).getHintTextColors()))) return;
        if (neatType.isInstance(view) && !chargeColor(state, Property.NEAT_TEXT, readNeat(view))) return;
        int l = view.getPaddingLeft(), t = view.getPaddingTop(), r = view.getPaddingRight(), b = view.getPaddingBottom();
        writing++;
        try {
            view.setBackground(copy); view.setPadding(l,t,r,b);
            copy.setState(view.getDrawableState());
            state.background = view.getBackground() == copy ? new Background(constant, copy, backgroundColor(original), role) : null;
        } finally { writing--; }
    }

    private Field resolveNinePatchField() {
        try {
            Class<?> state = Class.forName("android.graphics.drawable.NinePatchDrawable$NinePatchState",
                    false, NinePatchDrawable.class.getClassLoader());
            Field patch = field(state, "mNinePatch");
            if (patch.getType() != NinePatch.class) throw new NoSuchFieldException("NinePatchState.mNinePatch");
            return patch;
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            // A different Android implementation can still match direct resource states.
            feature.report(unavailable);
            return null;
        }
    }

    private Map<Object, Role> loadTrustedBackgrounds() {
        IdentityHashMap<Object, Role> result = new IdentityHashMap<>();
        // The 3180 mh/o_ selectors each contain one of the verified bzp/bzu leaves. Preload both
        // the selectors and their direct IDs to cover the host's layout and programmatic writes.
        registerPatch(result, 0x7f0804b5, Role.BUBBLE_INCOMING);
        registerPatch(result, 0x7f08053c, Role.BUBBLE_OUTGOING);
        registerPatch(result, 0x7f080460, Role.BUBBLE_INCOMING);
        registerPatch(result, 0x7f080495, Role.BUBBLE_OUTGOING);
        registerPatch(result, 0x7f080f80, Role.SURFACE);
        registerPatch(result, 0x7f080f81, Role.SURFACE);
        return java.util.Collections.unmodifiableMap(result);
    }

    private void registerPatch(Map<Object, Role> result, int id, Role role) {
        Drawable drawable = application.getResources().getDrawable(id, application.getTheme());
        DrawableContainerState selector = selectorState(drawable);
        if (selector != null && selector.getChildCount() == 1) drawable = selector.getChild(0);
        if (drawable.getClass() != NinePatchDrawable.class) return;
        Drawable.ConstantState state = drawable.getConstantState();
        Object key = patchKey(state);
        if (key != null) result.put(key, role);
    }

    private Object patchKey(Drawable.ConstantState state) {
        if (state == null || ninePatch == null || state.getClass() != ninePatch.getDeclaringClass()) return state;
        try {
            return ninePatch.get(state);
        } catch (IllegalAccessException inaccessible) {
            return state;
        }
    }

    private Role trustedRole(Drawable drawable, Map<Object, Role> trusted) {
        if (drawable.getClass() == NinePatchDrawable.class) return trusted.get(patchKey(drawable.getConstantState()));
        DrawableContainerState selector = selectorState(drawable);
        if (selector == null) return null;
        int count = selector.getChildCount();
        if (count < 1 || count > MAX_SELECTOR_STATES) return null;
        // AOSP gives each selector a separate state and mutates cloned children. The decoded
        // NinePatch object survives those copies. Verify every leaf before tinting a whole selector.
        Role role = null;
        for (int i = 0; i < count; i++) {
            Drawable child = selector.getChild(i);
            if (child.getClass() != NinePatchDrawable.class || child.getColorFilter() != null) return null;
            Role childRole = trusted.get(patchKey(child.getConstantState()));
            if (childRole == null || role != null && role != childRole) return null;
            role = childRole;
        }
        return role;
    }

    private static DrawableContainerState selectorState(Drawable drawable) {
        if (drawable.getClass() == StateListDrawable.class
                && drawable.getConstantState() instanceof DrawableContainerState state) return state;
        return null;
    }

    private boolean inChat(View view) {
        for (int depth=0; view!=null && depth<MAX_DEPTH; depth++) {
            String name = view.getClass().getName();
            if (view.getId() == CHAT_LAYOUT_ROOT_ID || view.getId() == 0x7f0a0f73
                    || name.equals("com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout")) return true;
            view = view.getParent() instanceof View parent ? parent : null;
        }
        return false;
    }

    private boolean recolorShape(Drawable drawable, MonetPalette palette, int depth) {
        if (depth > 3) return false;
        if (drawable.getClass() == ColorDrawable.class) {
            ColorDrawable color = (ColorDrawable) drawable;
            int mapped = mapNativeColor(color.getColor(), MonetColorPolicy.Use.BACKGROUND, palette);
            if (mapped == color.getColor()) return false;
            color.setColor(mapped); return true;
        }
        if (drawable.getClass() == GradientDrawable.class) {
            GradientDrawable shape = (GradientDrawable) drawable;
            if (shape.getColors() != null) return false;
            ColorStateList fill = shape.getColor();
            if (fill == null) return false;
            ColorStateList mapped = map(fill, MonetColorPolicy.Use.BACKGROUND, palette);
            if (mapped == fill) return false;
            shape.setColor(mapped); return true;
        }
        DrawableContainerState selector = selectorState(drawable);
        if (selector == null) return false;
        boolean changed = false;
        for (int i = 0; i < selector.getChildCount(); i++) {
            changed |= recolorShape(selector.getChild(i), palette, depth + 1);
        }
        return changed;
    }

    private boolean safeShape(Drawable drawable, int depth) {
        if (depth > 3 || drawable == null || drawable.getColorFilter() != null) return false;
        if (drawable.getClass() == ColorDrawable.class || drawable.getClass() == GradientDrawable.class) return true;
        DrawableContainerState selector = selectorState(drawable);
        if (selector == null || selector.getChildCount() > MAX_SELECTOR_STATES) return false;
        for (int i = 0; i < selector.getChildCount(); i++) {
            if (!safeShape(selector.getChild(i), depth + 1)) return false;
        }
        return true;
    }

    private static boolean backgroundStillOwned(Drawable current, Background snapshot) {
        if (current == null || current != snapshot.applied.get()) return false;
        if (current.getClass() == ColorDrawable.class || current.getClass() == GradientDrawable.class)
            return backgroundColor(current) == snapshot.appliedColor;
        return true;
    }

    @Override public void releaseBackground(View view) {
        State state = ownedState(view);
        if (state == null || state.background == null) return;
        Background background = state.background;
        if (backgroundStillOwned(view.getBackground(), background)) {
            writing++;
            try {
                int l = view.getPaddingLeft(), t = view.getPaddingTop(), r = view.getPaddingRight(), b = view.getPaddingBottom();
                view.setBackground(background.original.newDrawable(view.getResources()));
                view.setPadding(l, t, r, b);
            } finally { writing--; }
        }
        state.background = null;
        releaseCharge(state, state.backgroundCharge); state.backgroundCharge=null;
    }

    private void applyChatImage(View view, State state, MonetPalette palette) {
        if (!surfaces || !text || !(view instanceof ImageView image) || view.getId()!=CHAT_BACKGROUND_ID
                || !view.getClass().getName().equals("com.tencent.mm.ui.chatting.ChattingImageBGView")
                || MonetSurfaceHandoff.imageSuspended(view) || MonetSurfaceHandoff.backgroundSuspended(view) || foreign(view)) return;
        Drawable current=image.getDrawable();
        if(state.chatImage!=null && state.chatImage.applied.get()==current)return;
        if(current==null || current.getClass()!=ColorDrawable.class || current.getConstantState()==null) {
            state.chatImage=null;releaseCharge(state,state.chatImageCharge);state.chatImageCharge=null;return;
        }
        int original=((ColorDrawable)current).getColor();
        int mapped=mapNativeColor(original,MonetColorPolicy.Use.BACKGROUND,palette);
        if(mapped==original)return;
        if(state.chatImageCharge==null) {state.chatImageCharge=charge(state,BACKGROUND_BYTES);if(state.chatImageCharge==null)return;}
        ColorDrawable applied=new ColorDrawable(mapped);
        writing++;
        try {image.setImageDrawable(applied);state.chatImage=new Background(current.getConstantState(),applied,original,Role.BACKGROUND);}
        finally {writing--;}
    }

    @Override public void releaseImage(View view) {
        State state=ownedState(view);
        if(state!=null)restoreChatImage(view,state);
    }

    private void restoreChatImage(View view, State state) {
        if(state.chatImage==null)return;
        if(view instanceof ImageView image && image.getDrawable()==state.chatImage.applied.get())
            image.setImageDrawable(state.chatImage.original.newDrawable(view.getResources()));
        state.chatImage=null;releaseCharge(state,state.chatImageCharge);state.chatImageCharge=null;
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
        if (!active()) return;
        int requestedMode = application.getResources().getConfiguration().uiMode;
        boolean hostModeChanged = requestedMode != hostMode;
        if ((!hostModeChanged && (!source.equals(MonetSettings.SYSTEM) || Build.VERSION.SDK_INT < 31))
                || !palettePending.compareAndSet(false, true)) return;
        try {
            feature.submit(() -> {
                try {
                    MonetPalette nextLight = resolvePalette(false), nextDark = resolvePalette(true);
                    boolean changed = hostModeChanged || !same(light, nextLight) || !same(dark, nextDark);
                    if (!active() || !changed) return;
                    if (hostModeChanged) trustedBackgrounds = loadTrustedBackgrounds();
                    hostMode = requestedMode;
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
        if (property != Property.TEXT && property != Property.NEAT_TEXT) return MonetColorPolicy.Use.ACCENT;
        if (state.background != null && state.background.applied.get() == view.getBackground()) {
            if (state.background.surfaceRole == Role.BUBBLE_OUTGOING) return MonetColorPolicy.Use.TEXT_ON_OUTGOING;
        }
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

    private ColorStateList read(View view, Property property) {
        return switch (property) {
            case TEXT -> ((TextView) view).getTextColors();
            case NEAT_TEXT -> readNeat(view);
            case HINT -> ((TextView) view).getHintTextColors();
            case IMAGE -> ((ImageView) view).getImageTintList();
            case BUTTON -> ((CompoundButton) view).getButtonTintList();
            case PROGRESS -> ((ProgressBar) view).getProgressTintList();
            case PROGRESS_BACKGROUND -> ((ProgressBar) view).getProgressBackgroundTintList();
            case THUMB -> view instanceof SeekBar seek ? seek.getThumbTintList() : ((Switch) view).getThumbTintList();
            case TRACK -> ((Switch) view).getTrackTintList();
        };
    }

    private ColorStateList readNeat(View view) {
        try { return (ColorStateList) neatTextColors.get(view); }
        catch (IllegalAccessException failure) { throw new IllegalStateException("Neat color read", failure); }
    }

    private void write(View view, Property property, ColorStateList value) {
        switch (property) {
            case TEXT -> ((TextView) view).setTextColor(value);
            case NEAT_TEXT -> {
                try {
                    neatTextColors.set(view, value);
                    ((TextView) neatWrapped.invoke(view)).setTextColor(value);
                    neatRefresh.invoke(view);
                } catch (ReflectiveOperationException failure) { throw new IllegalStateException("Neat color write", failure); }
            }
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
        // 3180 t2/agr is the native night-mode wallpaper scrim, not a theme surface.
        if (view.getId() == CHAT_BACKGROUND_MASK_ID && inChat(view)) return true;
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

    private boolean chargeEntry(State state) {
        Object charge = charge(state, STATE_BYTES);
        state.entryCharge = charge;
        return charge != null;
    }

    private Object charge(State state, int bytes) {
        if (bytes <= 0 || retainedBytes + (long) bytes > JOURNAL_BYTES) { reportLimit(); return null; }
        Object key = new Object();
        try { journalBudget.put(key, Boolean.TRUE, bytes); }
        catch (Exception failure) { reportLimit(); return null; }
        state.weights.put(key, bytes);
        state.weight += bytes;
        retainedBytes += bytes;
        return key;
    }

    private boolean chargeColor(State state, Property property, ColorStateList colors) {
        if (colors == null) return true;
        try {
            int[] values = (int[]) stateColors.get(colors);
            int[][] states = (int[][]) stateSpecs.get(colors);
            if (values == null || states == null || values.length != states.length
                    || values.length > MAX_COLOR_STATES) return false;
            int entries = 0;
            for (int[] stateSet : states) entries += stateSet.length;
            if (entries > 64) return false;
            // Only changed properties are billed; each claim covers the largest supported original/applied state pair.
            int bytes = 1536;
            Object charge = state.colorCharges.get(property);
            if (charge == null) {
                charge = charge(state, bytes);
                if (charge == null) return false;
                state.colorCharges.put(property, charge);
            }
            return true;
        } catch (IllegalAccessException failure) {
            feature.report(failure);
            return false;
        }
    }

    private boolean chargeBackground(State state) {
        if (state.backgroundCharge != null) return true;
        state.backgroundCharge = charge(state, BACKGROUND_BYTES);
        return state.backgroundCharge != null;
    }

    private void releaseCharge(State state, Object charge) {
        if (charge == null) return;
        Integer bytes = state.weights.get(charge);
        if (bytes == null) return;
        try { journalBudget.remove(charge); }
        catch (Exception failure) { feature.report(failure); return; }
        state.weights.remove(charge);
        state.weight -= bytes;
        retainedBytes -= bytes;
    }

    private void releaseColorCharge(State state, Property property) {
        releaseCharge(state, state.colorCharges.remove(property));
    }

    private void prune() {
        journal.removeIf(state -> {
            if (state.view.get() != null) return false;
            for (Object charge : List.copyOf(state.weights.keySet())) releaseCharge(state, charge);
            return state.weights.isEmpty();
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
                    releaseColorCharge(state, entry.getKey());
                    iterator.remove();
                } catch (RuntimeException error) {
                    if (failure == null) failure = error;
                    else failure.addSuppressed(error);
                }
            }
            try { restoreNative(view, state); }
            catch (RuntimeException error) { if (failure == null) failure = error; else failure.addSuppressed(error); }
            try { restoreChatImage(view, state); }
            catch (RuntimeException error) { if (failure == null) failure = error; else failure.addSuppressed(error); }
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
