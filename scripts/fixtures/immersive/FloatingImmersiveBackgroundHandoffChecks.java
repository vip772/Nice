package com.nice.mm.runtime;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.view.View;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.floating.FloatingMutationLedger;
import com.nice.mm.runtime.host.monet.MonetSurfaceHandoff;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import kotlin.Unit;

/** Production snapshots, setter callback and ledger; Android/native setter dispatch is a JVM double. */
public final class FloatingImmersiveBackgroundHandoffChecks {
    @FunctionalInterface private interface MainAction { void run() throws Exception; }

    private static void onMain(MainAction action) throws Exception {
        Exception[] failure = {null};
        Looper.onMain(() -> {
            try { action.run(); } catch (Exception next) { failure[0] = next; }
        });
        if (failure[0] != null) throw failure[0];
    }

    /**
     * Android's setBackground delegates to the intercepted setBackgroundDrawable target.
     * The shared platform fixture has plain setters, so only this explicit test view
     * dispatches that target through the actually installed API102 callback. Its body
     * writes the platform value once; the production immersive callback may reenter.
     */
    private static final class SetterView extends View {
        private final Method setter;
        private final Method colorSetter;
        private boolean dispatch;
        Drawable nativeColor;
        int dispatches;

        SetterView(Activity activity) throws Exception {
            super(activity);
            setter = View.class.getDeclaredMethod("setBackgroundDrawable", Drawable.class);
            colorSetter = View.class.getDeclaredMethod("setBackgroundColor", int.class);
        }

        @Override public void setBackgroundColor(int value) {
            nativeColor = new android.graphics.drawable.ColorDrawable(value);
            if (!dispatch) { super.setBackground(nativeColor); return; }
            try {
                dispatches++;
                ImmersiveRuntimeRegressionChecks.invoke(colorSetter, this, new Object[]{value}, () -> {
                    super.setBackground(nativeColor);
                    return null;
                });
            } catch (Throwable failure) { throw new AssertionError("JVM color setter dispatch", failure); }
        }

        @Override public void setBackground(Drawable value) {
            if (!dispatch) { super.setBackground(value); return; }
            try {
                dispatches++;
                ImmersiveRuntimeRegressionChecks.invoke(setter, this, new Object[]{value}, () -> {
                    super.setBackground(value);
                    return null;
                });
            } catch (Throwable failure) { throw new AssertionError("JVM setter dispatch", failure); }
        }
    }

    /** Uses actual production surface registration/restore; only bitmap readiness is injected. */
    private static final class LiveSurface {
        final Object runtime;
        final Object state;
        final Object snapshot;
        final SetterView view;
        final Drawable marker;
        final Map<View, Object> surfaces;

        LiveSurface(SideOwnerChecks.Session session, Drawable original) throws Exception {
            this(session, nativeView(original), original);
        }

        private static SetterView nativeView(Drawable original) throws Exception {
            SetterView view = new SetterView(new Activity());
            view.setBackground(original);
            return view;
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        LiveSurface(SideOwnerChecks.Session session, SetterView target, Drawable original) throws Exception {
            runtime = ImmersiveRuntimeRegressionChecks.runtime(session);
            view = target;
            Activity activity = (Activity) view.getContext();
            state = ImmersiveRuntimeRegressionChecks.call(runtime, "ensureState", activity);
            Class<?> slotType = Class.forName("com.nice.mm.runtime.host.immersive.BackgroundBeautySettings$Slot");
            Object chat = Enum.valueOf((Class) slotType, "CHAT");
            Class<?> loadedType = Class.forName("com.nice.mm.runtime.host.immersive.BackgroundBeautyRuntime$LoadedBitmap");
            Constructor<?> loaded = loadedType.getDeclaredConstructor(int.class, Bitmap.class);
            loaded.setAccessible(true);
            // A ready in-memory JVM bitmap selects the production setter repair branch;
            // no image decode, IO, worker race or Android pixel behavior is asserted here.
            ((Map<Object, Object>) field(state, "loadedBitmaps").get(state))
                    .put(chat, loaded.newInstance(0, new Bitmap(1, 1, 0xff123456)));
            view.dispatch = true;
            ImmersiveRuntimeRegressionChecks.call(runtime, "setTransparentSurface", state, view, chat, false, false);
            surfaces = (Map<View, Object>) field(state, "surfaces").get(state);
            snapshot = surfaces.get(view);
            marker = view.getBackground();
            check(snapshot != null && marker != null && marker != original,
                    "production transparent surface creates its actual snapshot and marker");
            check(original(snapshot) == original, "immersive captures the exact preceding background");

        }

        void restore() throws Exception {
            ImmersiveRuntimeRegressionChecks.call(runtime, "restoreSurface", view, snapshot);
            surfaces.remove(view);
        }

        void released(FloatingMutationLedger... ledgers) throws Exception {
            for (FloatingMutationLedger ledger : ledgers)
                check(ledger.cleanupComplete(), "floating cleanup completes after both owners retire");
            check(!surfaces.containsKey(view) && !field(snapshot, "backgroundRestoreRegistered").getBoolean(snapshot),
                    "production restore removes its surface and background restore callback");
            check(view.getTag(0x7e0f4e42) == null && view.getTag(0x7e0f4e45) == null,
                    "retired background handoff and floating ledger leave no view claims");
        }

        void floating(FloatingMutationLedger ledger, Drawable value) throws Exception {
            int before = view.dispatches;
            applyFloating(ledger, view, value);
            check(view.dispatches >= before + 2 && view.getBackground() == marker,
                    "actual immersive setter after synchronously reinstalls the same marker");
            check(original(snapshot) == value,
                    "actual setter callback records floating value as its restore baseline");
        }
    }
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static Field field(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
    private static Object snapshot(View view) throws Exception {
        Class<?> type = Class.forName("com.nice.mm.runtime.host.immersive.BackgroundBeautyRuntime$SurfaceSnapshot");
        Constructor<?> constructor = type.getDeclaredConstructor(View.class);
        constructor.setAccessible(true);
        return constructor.newInstance(view);
    }
    private static void applyFloating(FloatingMutationLedger ledger, View view, Drawable value) {
        ledger.background(view, () -> { view.setBackground(value); return Unit.INSTANCE; });
    }
    private static void bind(Object snapshot, View view, Drawable applied) throws Exception {
        field(snapshot, "appliedBackground").set(snapshot, applied);
        field(snapshot, "backgroundRestoreRegistered").setBoolean(snapshot, true);
        MonetSurfaceHandoff.bindBackgroundRestore(view, (MonetSurfaceHandoff.BackgroundRestore) snapshot);
    }
    private static void unbind(Object snapshot, View view) throws Exception {
        field(snapshot, "backgroundRestoreRegistered").setBoolean(snapshot, false);
        MonetSurfaceHandoff.unbindBackgroundRestore(view, (MonetSurfaceHandoff.BackgroundRestore) snapshot);
    }
    private static Drawable original(Object snapshot) throws Exception {
        return (Drawable) field(snapshot, "originalBackground").get(snapshot);
    }
    private static void footerFirst(FeatureContext context) throws Exception {
        Drawable nativeValue = new Drawable(), floating = new Drawable(), immersive = new Drawable();
        View view = new View(new android.content.Context()); view.setBackground(nativeValue);
        FloatingMutationLedger ledger = new FloatingMutationLedger(context, 16);
        applyFloating(ledger, view, floating);
        Object snapshot = snapshot(view); bind(snapshot, view, immersive); view.setBackground(immersive);
        ledger.close();
        check(original(snapshot) == nativeValue && view.getBackground() == immersive,
                "retired footer rebases the actual immersive snapshot without writing through it");
        unbind(snapshot, view); view.setBackground(original(snapshot)); MonetSurfaceHandoff.resumeBackground(view);
        check(view.getBackground() == nativeValue, "footer-first close must not resurrect its drawable");
    }
    private static void immersiveFirst(FeatureContext context) throws Exception {
        Drawable nativeValue = new Drawable(), floating = new Drawable(), immersive = new Drawable();
        View view = new View(new android.content.Context()); view.setBackground(nativeValue);
        FloatingMutationLedger ledger = new FloatingMutationLedger(context, 16);
        applyFloating(ledger, view, floating);
        Object snapshot = snapshot(view); bind(snapshot, view, immersive); view.setBackground(immersive);
        unbind(snapshot, view); view.setBackground(original(snapshot)); MonetSurfaceHandoff.resumeBackground(view);
        ledger.close();
        check(view.getBackground() == nativeValue, "immersive-first close preserves footer's live restoration");
    }
    private static void lowerFloatingOwner(FeatureContext context) throws Exception {
        Drawable nativeValue = new Drawable(), lower = new Drawable(), upper = new Drawable(), immersive = new Drawable();
        View view = new View(new android.content.Context()); view.setBackground(nativeValue);
        FloatingMutationLedger header = new FloatingMutationLedger(context, 16);
        FloatingMutationLedger footer = new FloatingMutationLedger(context, 16);
        applyFloating(header, view, lower); applyFloating(footer, view, upper);
        Object snapshot = snapshot(view); bind(snapshot, view, immersive); view.setBackground(immersive);
        footer.close();
        check(original(snapshot) == lower && view.getBackground() == immersive,
                "retiring top owner hands off to the still-live lower floating layer");
        unbind(snapshot, view); view.setBackground(original(snapshot)); MonetSurfaceHandoff.resumeBackground(view);
        header.close();
        check(view.getBackground() == nativeValue, "remaining lower owner restores the original baseline last");
    }
    private static void fixtureContracts(FeatureContext context) throws Exception {
        check(Looper.myLooper() == null, "driver starts outside the simulated main Looper");
        onMain(() -> {
            check(Looper.myLooper() == Looper.getMainLooper(), "main action has the main Looper");
            Looper.onMain(() -> check(Looper.myLooper() == Looper.getMainLooper(), "nested main Looper"));
            try { Looper.onMain(() -> { throw new IllegalArgumentException("fixture sentinel"); }); }
            catch (IllegalArgumentException expected) { /* Verify finally preserves the outer scope. */ }
            check(Looper.myLooper() == Looper.getMainLooper(), "nested exception preserves outer main scope");
            Throwable[] failure = {null};
            boolean[] delivered = {false};
            Thread worker = new Thread(() -> {
                try {
                    check(Looper.myLooper() == null, "worker never inherits the main Looper");
                    check(new android.os.Handler(Looper.getMainLooper()).post(() -> {
                        check(Looper.myLooper() == Looper.getMainLooper(), "queued cleanup has main Looper");
                        delivered[0] = true;
                    }), "worker main callback accepted");
                } catch (Throwable next) { failure[0] = next; }
            }, "handoff-fixture-contract");
            worker.start();
            worker.join(3000);
            check(!worker.isAlive() && failure[0] == null, "worker Looper contract: " + failure[0]);
            android.os.Handler.drain();
            check(delivered[0], "queued worker callback actually executes on drain");
        });
        check(Looper.myLooper() == null, "main action restores the caller Looper");
        FloatingMutationLedger rejected = new FloatingMutationLedger(context, 16);
        boolean refused = false;
        try { applyFloating(rejected, new View(new Activity()), new Drawable()); }
        catch (IllegalStateException expected) { refused = true; }
        check(refused, "actual production ledger still rejects off-main writes");
        onMain(() -> {
            rejected.close();
            check(rejected.cleanupComplete(), "rejected off-main write leaves no cleanup debt");
            int oldSdk = android.os.Build.VERSION.SDK_INT;
            Field sdk = android.os.Build.VERSION.class.getDeclaredField("SDK_INT");
            check(!java.lang.reflect.Modifier.isFinal(sdk.getModifiers()), "SDK_INT fixture remains writable");
            try {
                for (int api : new int[]{27, 28, 29, 30, 36}) {
                    sdk.setInt(null, api);
                    check(android.os.Build.VERSION.SDK_INT == api, "API branch reads the runtime SDK field");
                    Activity activity = new Activity();
                    android.view.Window window = activity.getWindow();
                    check(window.getContext() == activity && window.getDecorView().getContext() == activity,
                            "Window retains exact Activity context");
                    window.setStatusBarColor(11); window.setNavigationBarColor(12);
                    window.setNavigationBarDividerColor(13);
                    window.setStatusBarContrastEnforced(true); window.setNavigationBarContrastEnforced(true);
                    window.setDecorFitsSystemWindows(true);
                    FloatingMutationLedger ledger = new FloatingMutationLedger(context, 16);
                    ledger.window(window, () -> {
                        window.setStatusBarColor(21); window.setNavigationBarColor(22);
                        if (api >= 28) window.setNavigationBarDividerColor(23);
                        if (api >= 29) {
                            window.setStatusBarContrastEnforced(false); window.setNavigationBarContrastEnforced(false);
                        }
                        return Unit.INSTANCE;
                    });
                    ledger.edgeToEdge(window);
                    check(api < 30 || !window.decorFitsSystemWindows(), "edge-to-edge getter reflects setter");
                    ledger.close();
                    check(ledger.cleanupComplete() && window.getStatusBarColor() == 11 &&
                                    window.getNavigationBarColor() == 12 && window.getNavigationBarDividerColor() == 13 &&
                                    window.isStatusBarContrastEnforced() && window.isNavigationBarContrastEnforced() &&
                                    window.decorFitsSystemWindows() && window.getDecorView().getSystemUiVisibility() == 0,
                            "production window ledger restores all supported API properties: " + api);
                }
            } finally { sdk.setInt(null, oldSdk); }
        });
        System.out.println("PASS JVM main/worker/queued Looper contract, off-main rejection and writable API27/28/29/30/36 Window restoration");
    }

    private static void floatingEnabledBeforeImmersive(SideOwnerChecks.Session session) throws Exception {
        for (boolean emptyNative : new boolean[]{false, true}) {
            for (boolean emptyFloating : new boolean[]{false, true}) {
                for (boolean floatingClosesFirst : new boolean[]{false, true}) {
                    Drawable nativeValue = emptyNative ? null : new Drawable();
                    Drawable floating = emptyFloating ? null : new Drawable();
                    SetterView view = LiveSurface.nativeView(nativeValue);
                    view.dispatch = true;
                    FloatingMutationLedger ledger = new FloatingMutationLedger(session.context, 16);
                    applyFloating(ledger, view, floating);
                    LiveSurface live = new LiveSurface(session, view, floating);
                    if (floatingClosesFirst) {
                        int writes = view.dispatches;
                        ledger.close();
                        check(ledger.cleanupComplete() && view.dispatches == writes &&
                                        original(live.snapshot) == nativeValue && view.getBackground() == live.marker,
                                "floating-first enable rebases production snapshot without overwriting live marker");
                        live.restore();
                    } else {
                        live.restore();
                        check(view.getBackground() == floating, "production immersive restore reveals live floating layer");
                        ledger.close();
                    }
                    check(ledger.cleanupComplete() && view.getBackground() == nativeValue,
                            "floating-first enable and both close orders restore exact native or null background");
                    live.released(ledger);
                }
            }
        }
    }

    private static void immersiveEnabledBeforeFloating(SideOwnerChecks.Session session) throws Exception {
        for (boolean emptyNative : new boolean[]{false, true}) {
            for (boolean emptyFloating : new boolean[]{false, true}) {
                for (boolean floatingClosesFirst : new boolean[]{false, true}) {
                    Drawable nativeValue = emptyNative ? null : new Drawable();
                    Drawable floating = emptyFloating ? null : new Drawable();
                    LiveSurface live = new LiveSurface(session, nativeValue);
                    FloatingMutationLedger ledger = new FloatingMutationLedger(session.context, 16);
                    live.floating(ledger, floating);
                    if (floatingClosesFirst) {
                        int writes = live.view.dispatches;
                        ledger.close();
                        check(ledger.cleanupComplete(), "floating owner completes while immersive remains live");
                        check(live.view.getBackground() == live.marker && original(live.snapshot) == nativeValue,
                                "immersive-first enable: closing floating rebases its logical native baseline");
                        check(live.view.dispatches == writes,
                                "closing floating never writes through the live immersive marker");
                        live.restore();
                    } else {
                        live.restore();
                        check(live.view.getBackground() == floating,
                                "closing immersive first exposes the still-live floating background");
                        ledger.close();
                    }
                    check(live.view.getBackground() == nativeValue,
                            "both close orders restore exact native or null background after immersive-first enable");
                    live.released(ledger);
                }
            }
        }
    }

    private static void liveFloatingLayers(SideOwnerChecks.Session session) throws Exception {
        for (boolean lowerClosesFirst : new boolean[]{false, true}) {
            Drawable nativeValue = new Drawable(), lower = new Drawable(), upper = new Drawable();
            LiveSurface live = new LiveSurface(session, nativeValue);
            FloatingMutationLedger header = new FloatingMutationLedger(session.context, 16);
            FloatingMutationLedger footer = new FloatingMutationLedger(session.context, 16);
            live.floating(header, lower);
            live.floating(footer, upper);
            if (lowerClosesFirst) {
                header.close();
                check(original(live.snapshot) == upper && live.view.getBackground() == live.marker,
                        "retiring lower owner preserves the live upper logical layer");
                footer.close();
                check(original(live.snapshot) == nativeValue && live.view.getBackground() == live.marker,
                        "last upper owner bypasses the retired lower layer");
                live.restore();
            } else {
                footer.close();
                check(original(live.snapshot) == lower && live.view.getBackground() == live.marker,
                        "retiring upper owner hands its logical baseline to the surviving lower layer");
                live.restore();
                check(live.view.getBackground() == lower, "immersive close reveals surviving lower owner");
                header.close();
            }
            check(live.view.getBackground() == nativeValue, "both floating retirement orders preserve native baseline");
            live.released(header, footer);
        }
    }

    private static void nativeLaterWrite(SideOwnerChecks.Session session) throws Exception {
        for (boolean emptyNativeWrite : new boolean[]{false, true}) {
            for (boolean floatingClosesFirst : new boolean[]{false, true}) {
                for (String setter : new String[]{"background", "drawable", "color"}) {
                    if (setter.equals("color") && emptyNativeWrite) continue;
                    Drawable nativeValue = new Drawable(), floating = new Drawable();
                    Drawable later = emptyNativeWrite ? null : new Drawable();
                    LiveSurface live = new LiveSurface(session, nativeValue);
                    FloatingMutationLedger ledger = new FloatingMutationLedger(session.context, 16);
                    live.floating(ledger, floating);
                    switch (setter) {
                        case "background" -> live.view.setBackground(later);
                        case "drawable" -> live.view.setBackgroundDrawable(later);
                        case "color" -> {
                            live.view.setBackgroundColor(0xff246813);
                            later = live.view.nativeColor;
                        }
                        default -> throw new AssertionError(setter);
                    }
                    check(original(live.snapshot) == later && live.view.getBackground() == live.marker,
                            "actual " + setter + " callback retains a later native or null write behind its marker");
                    if (floatingClosesFirst) {
                        ledger.close();
                        check(original(live.snapshot) == later && live.view.getBackground() == live.marker,
                                "retired floating generation cannot overwrite later native logical background");
                        live.restore();
                    } else {
                        live.restore();
                        check(live.view.getBackground() == later, "immersive restore exposes later native background");
                        ledger.close();
                    }
                    check(ledger.cleanupComplete() && live.view.getBackground() == later,
                            "both close orders preserve exact later native or null background for " + setter);
                    live.released(ledger);
                }
            }
        }
    }

    private static void systemLayoutOrders(SideOwnerChecks.Session session) throws Exception {
        final int all = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        int[][] permutations = {{0,1,2},{0,2,1},{1,0,2},{1,2,0},{2,0,1},{2,1,0}};
        Object runtime = ImmersiveRuntimeRegressionChecks.runtime(session);
        for (int[] enable : permutations) for (int[] disable : permutations) {
            for (boolean nativeLater : new boolean[]{false, true}) for (int cycle = 0; cycle < 20; cycle++) {
                Activity activity = new Activity();
                View decor = activity.getWindow().getDecorView();
                activity.getWindow().setStatusBarColor(0xff123456);
                int base = 8192 | View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
                decor.setSystemUiVisibility(base);
                FloatingMutationLedger header = new FloatingMutationLedger(session.context, 16);
                FloatingMutationLedger footer = new FloatingMutationLedger(session.context, 16);
                Object state = null;
                for (int owner : enable) {
                    if (owner == 0) {
                        header.edgeToEdge(activity.getWindow());
                        header.transparentStatusBar(activity.getWindow());
                    }
                    else if (owner == 1) footer.edgeToEdge(activity.getWindow());
                    else {
                        state = ImmersiveRuntimeRegressionChecks.call(runtime, "ensureState", activity);
                        ImmersiveRuntimeRegressionChecks.call(runtime, "applySystemBars", state);
                    }
                }
                check(decor.getSystemUiVisibility() == (base | all), "all actual owners hold layout bits");
                if (nativeLater) {
                    decor.setSystemUiVisibility((all & ~View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN) | 16);
                    activity.getWindow().setStatusBarColor(0xffabcdef);
                    // The platform double does not dispatch PhoneWindow hooks. Explicitly
                    // drive the header's existing later-color repair via its real ledger.
                    header.transparentStatusBar(activity.getWindow());
                }
                for (int index = 0; index < disable.length; index++) {
                    int owner = disable[index];
                    if (owner == 0) header.close();
                    else if (owner == 1) footer.close();
                    else ImmersiveRuntimeRegressionChecks.call(runtime, "restoreSystemBars", state);
                    int expected = index < 2 ? all | (nativeLater ? 16 : 8192) :
                            nativeLater ? (base & all) | 16 : base;
                    boolean statusHeld = false;
                    for (int remaining = index + 1; remaining < disable.length; remaining++)
                        if (disable[remaining] != 1) statusHeld = true;
                    check(activity.getWindow().getStatusBarColor() ==
                                    (statusHeld ? 0 : nativeLater ? 0xffabcdef : 0xff123456),
                            "transparent status owners retain shared color then restore native baseline");
                    check(decor.getSystemUiVisibility() == expected,
                            "actual apply/restoreSystemBars and both ledgers retain remaining owner and native baseline");
                }
                check(header.cleanupComplete() && footer.cleanupComplete() &&
                                activity.getWindow().decorFitsSystemWindows() && decor.getTag(0x7e0f4e43) == null &&
                                decor.getTag(0x7e0f4e46) == null,
                        "all actual owners complete, restore decor-fit and remove layout claims");
                ImmersiveRuntimeRegressionChecks.call(runtime, "clearActivity", activity);
            }
        }
        System.out.println("PASS actual immersive apply/restoreSystemBars plus header/footer ledgers: 1440 cycles, all enable/close permutations, later native flags and final cleanup");
    }

    private static final class StatusActivity extends com.tencent.mm.ui.chatting.ChattingUI {
        final StatusWindow statusWindow = new StatusWindow(this);
        @Override public android.view.Window getWindow() { return statusWindow; }
    }
    private static final class FailingFlagView extends View {
        boolean failBefore,failAfter;
        FailingFlagView(Activity activity){super(activity);}
        @Override public void setSystemUiVisibility(int value){
            if(failBefore)throw new IllegalStateException("layout restore before fixture");
            super.setSystemUiVisibility(value);
            if(failAfter)throw new IllegalStateException("layout restore after fixture");
        }
    }
    private static final class StatusWindow extends com.android.internal.policy.PhoneWindow {
        final Method setter;
        boolean dispatch,failBefore,failAfter;
        int dispatches;
        StatusWindow(Activity activity) {
            super(activity);decor=new FailingFlagView(activity);
            try { setter = com.android.internal.policy.PhoneWindow.class.getDeclaredMethod("setStatusBarColor", int.class); }
            catch (Exception failure) { throw new AssertionError(failure); }
        }
        @Override public void setStatusBarColor(int color) {
            if(failBefore)throw new IllegalStateException("status restore before fixture");
            if (!dispatch) {
                super.setStatusBarColor(color);
                if(failAfter)throw new IllegalStateException("status restore after fixture");
                return;
            }
            Object[] args = {color};
            try {
                dispatches++;
                ImmersiveRuntimeRegressionChecks.invoke(setter, this, args, () -> {
                    super.setStatusBarColor((Integer) args[0]); return null;
                });
            } catch (Throwable failure) { throw new AssertionError("explicit PhoneWindow setter dispatch", failure); }
        }
    }
    private static void statusBarOrders(SideOwnerChecks.Session session, boolean legacy) throws Exception {
        Object runtime = ImmersiveRuntimeRegressionChecks.runtime(session);
        for (boolean headerFirst : new boolean[]{false,true}) for (boolean headerClosesFirst : new boolean[]{false,true}) {
            for (int later : new int[]{0xffabcdef, 0}) for (int cycle=0;cycle<20;cycle++) {
                StatusActivity activity = new StatusActivity();
                StatusWindow window = activity.statusWindow;
                window.setStatusBarColor(0xff123456);window.dispatch=true;
                FloatingMutationLedger header = new FloatingMutationLedger(session.context,16);
                Object state;
                if (!headerFirst) {
                    state=ImmersiveRuntimeRegressionChecks.call(runtime,"ensureState",activity);
                    ImmersiveRuntimeRegressionChecks.call(runtime,"applySystemBars",state);
                } else state=null;
                if (legacy) header.window(window,()->{window.setStatusBarColor(0);return Unit.INSTANCE;});
                else header.transparentStatusBar(window);
                if (headerFirst) {
                    state=ImmersiveRuntimeRegressionChecks.call(runtime,"ensureState",activity);
                    ImmersiveRuntimeRegressionChecks.call(runtime,"applySystemBars",state);
                }
                // An exact native setter callback, not a hand-written rememberNativeColor call.
                window.setStatusBarColor(later);
                check(window.dispatches>0 && window.getStatusBarColor()==0,"actual source-31 before hook coerces native status color");
                if (headerClosesFirst) header.close();
                else ImmersiveRuntimeRegressionChecks.call(runtime,"restoreSystemBars",state);
                check(window.getStatusBarColor()==0,"closing one actual owner must retain the other transparent status claim");
                if (headerClosesFirst) ImmersiveRuntimeRegressionChecks.call(runtime,"restoreSystemBars",state);
                else header.close();
                check(header.cleanupComplete() && window.getStatusBarColor()==later,
                        "last actual owner restores exact later native color, including zero, through source-31 hook");
                check(window.getDecorView().getTag(0x7e0f4e46)==null,"actual final status release leaves no claims");
                ImmersiveRuntimeRegressionChecks.call(runtime,"clearActivity",activity);
            }
        }
        System.out.println("PASS exact production PhoneWindow source-31 callback plus both status owners:160 cycles, enable/close orders, opaque/transparent native writes and final setter bypass");
    }

    private static void immersiveRestoreRetry(SideOwnerChecks.Session session) throws Exception {
        Object runtime=ImmersiveRuntimeRegressionChecks.runtime(session);
        for (boolean flags : new boolean[]{false,true}) for (boolean after : new boolean[]{false,true}) {
                StatusActivity activity=new StatusActivity();StatusWindow window=activity.statusWindow;
                window.setStatusBarColor(55);window.getDecorView().setSystemUiVisibility(8192);
                Object state=ImmersiveRuntimeRegressionChecks.call(runtime,"ensureState",activity);
                ImmersiveRuntimeRegressionChecks.call(runtime,"applySystemBars",state);
                FailingFlagView decor=(FailingFlagView)window.getDecorView();
                if(flags){decor.failBefore=!after;decor.failAfter=after;}
                else{window.failBefore=!after;window.failAfter=after;}
                boolean failed=false;
                try{ImmersiveRuntimeRegressionChecks.call(runtime,"clearActivity",activity);}
                catch(Exception expected){failed=true;}
                check(failed && decor.getTag(0x7e0f4e31)==state,"failed clearActivity retains exact strong decor state and retry index");
                decor.failBefore=decor.failAfter=window.failBefore=window.failAfter=false;
                ImmersiveRuntimeRegressionChecks.call(runtime,"clearActivity",activity);
                check(window.getStatusBarColor()==55 && decor.getSystemUiVisibility()==8192 &&
                                decor.getTag(0x7e0f4e31)==null && decor.getTag(0x7e0f4e43)==null && decor.getTag(0x7e0f4e46)==null,
                        "clearActivity retry restores exact native bars and clears all owner tags");
            }
        System.out.println("PASS actual immersive clearActivity retains failed status/layout before/after-write restore states for retry");
    }

    private static void destroyRestoreRetries() throws Exception {
        for(boolean flags:new boolean[]{false,true})for(boolean after:new boolean[]{false,true}){
            try(var session=new SideOwnerChecks.Session("four_page_immersive")){
                session.values.put("four_page_immersive.chat",ImmersiveRuntimeRegressionChecks.image(902));
                session.enable(true);ImmersiveRuntimeRegressionChecks.awaitWorker(session.owner);
                onMain(()->{
                    Object runtime=ImmersiveRuntimeRegressionChecks.runtime(session);
                    StatusActivity activity=new StatusActivity();StatusWindow window=activity.statusWindow;
                    window.setStatusBarColor(77);window.getDecorView().setSystemUiVisibility(8192);
                    Object state=ImmersiveRuntimeRegressionChecks.call(runtime,"ensureState",activity);
                    ImmersiveRuntimeRegressionChecks.call(runtime,"applySystemBars",state);
                    FailingFlagView decor=(FailingFlagView)window.getDecorView();
                    if(flags){decor.failBefore=!after;decor.failAfter=after;}
                    else{window.failBefore=!after;window.failAfter=after;}
                    boolean failed=false;
                    try{ImmersiveRuntimeRegressionChecks.call(runtime,"destroy");}catch(Exception expected){failed=true;}
                    check(failed && decor.getTag(0x7e0f4e31)==state,"failed destroy retains exact decor state and weak runtime index");
                    decor.failBefore=decor.failAfter=window.failBefore=window.failAfter=false;
                    ImmersiveRuntimeRegressionChecks.call(runtime,"destroy");
                    check(window.getStatusBarColor()==77 && decor.getSystemUiVisibility()==8192 &&
                                    decor.getTag(0x7e0f4e31)==null && decor.getTag(0x7e0f4e43)==null && decor.getTag(0x7e0f4e46)==null,
                            "destroy retry restores status/layout baselines and clears all claims");
                });
            }
        }
        System.out.println("PASS actual immersive destroy before/after setter failures retain exact state for second destroy retry");
    }

    private static void headerStylePreservesLiveSurface(SideOwnerChecks.Session session) throws Exception {
        Class<?> visualsType = Class.forName("com.nice.mm.runtime.host.floating.FloatingChatCardVisuals");
        Constructor<?> constructor = visualsType.getDeclaredConstructor(FloatingMutationLedger.class);
        constructor.setAccessible(true);
        Method apply = visualsType.getDeclaredMethod("applyIntegratedSurface", View.class, int.class, boolean.class);
        apply.setAccessible(true);
        Method close = visualsType.getDeclaredMethod("close"); close.setAccessible(true);
        for (boolean immersiveFirst : new boolean[]{false, true}) {
            for (boolean headerClosesFirst : new boolean[]{false, true}) {
                Drawable nativeValue = new android.graphics.drawable.ColorDrawable(0xfff7f7f7);
                SetterView view = new SetterView(new Activity()); view.setBackground(nativeValue);
                FloatingMutationLedger ledger = new FloatingMutationLedger(session.context, 16);
                Object visuals = constructor.newInstance(ledger);
                if (!immersiveFirst) apply.invoke(visuals, view, 16, true);
                LiveSurface live = new LiveSurface(session, view, view.getBackground());
                int writes = view.dispatches;
                for (int frame = 0; frame < 20; frame++) {
                    apply.invoke(visuals, view, 16, true);
                    check(view.dispatches == writes && view.getBackground() == live.marker,
                            "Header style must rebase its logical background without setter dispatch through a live immersive marker");
                    check(MonetSurfaceHandoff.transparentChrome(view), "Live chrome ownership remains registered");
                }
                if (headerClosesFirst) {
                    ledger.close();
                    check(view.getBackground() == live.marker && original(live.snapshot) == nativeValue,
                            "Header close preserves live marker and restores its saved native baseline");
                    live.restore();
                } else {
                    live.restore();
                    ledger.close();
                }
                close.invoke(visuals);
                check(view.getBackground() == nativeValue, "Both close orders restore exact native background");
                live.released(ledger);
            }
        }
        System.out.println("PASS actual header visuals + immersive setter callback: both enable/close orders, 80 stable style applications, zero setter dispatch through live marker, exact native restore and no residual claims; JVM bodies, not device flicker proof");
    }

    public static void main(String[] args) throws Exception {
        try (var session = new SideOwnerChecks.Session("four_page_immersive")) {
            session.values.put("four_page_immersive.chat", ImmersiveRuntimeRegressionChecks.image(901));
            session.enable(true);
            ImmersiveRuntimeRegressionChecks.awaitWorker(session.owner);
            if (args.length>0 && args[0].equals("--legacy-status")) {
                Object beforeRuntime=ImmersiveRuntimeRegressionChecks.runtime(session);
                ImmersiveRuntimeRegressionChecks.call(beforeRuntime,"installBackgroundWriteHook");
                onMain(()->statusBarOrders(session,true));
                return;
            }
            fixtureContracts(session.context);
            onMain(() -> {
                footerFirst(session.context);
                immersiveFirst(session.context);
                lowerFloatingOwner(session.context);
            });
            ImmersiveRuntimeRegressionChecks.awaitWorker(session.owner);
            Object runtime = ImmersiveRuntimeRegressionChecks.runtime(session);
            check(Boolean.TRUE.equals(ImmersiveRuntimeRegressionChecks.call(runtime, "installBackgroundWriteHook")),
                    "production immersive background setter callbacks install");
            onMain(() -> headerStylePreservesLiveSurface(session));
            if (args.length > 0 && args[0].equals("--header-style")) return;
            onMain(() -> {
                for (int cycle = 0; cycle < 20; cycle++) {
                    floatingEnabledBeforeImmersive(session);
                    immersiveEnabledBeforeFloating(session);
                    liveFloatingLayers(session);
                    nativeLaterWrite(session);
                }
            });
            onMain(() -> systemLayoutOrders(session));
            onMain(() -> statusBarOrders(session,false));
            onMain(() -> immersiveRestoreRetry(session));
            check(session.errors.isEmpty(), "no isolated production hook failures: " + session.errors);
        }
        destroyRestoreRetries();
        System.out.println("PASS actual immersive runtime snapshot, background/drawable/color setter after and floating ledger: 20 cycles of both enable/close orders, native/null baselines, live layers and later native writes; Android setter dispatch is an explicit JVM double, not ART/pixels");
    }
}
