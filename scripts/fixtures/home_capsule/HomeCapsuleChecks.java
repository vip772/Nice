package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import android.app.Application;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.features.homecapsule.HomeCapsuleFeature;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;

/** Real owner, registry, budgets and sharing. Android/native bodies only are doubles. */
public final class HomeCapsuleChecks {
    private static final String ID = HomeCapsuleSettings.ID;
    private static final int ROW = 0x7f0a16a8;
    private static final int TAG = 0x7e0f4e63;
    private static int assertions;
    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }
    private static Method binding(String name) throws Exception {
        return Class.forName(name).getDeclaredMethod("getView", int.class, View.class, ViewGroup.class);
    }
    private static void ui(Runnable action) { Looper.onMain(action); }
    private static final class Run implements AutoCloseable {
        final Application app = new Application();
        final com.tencent.mm.ui.LauncherUI activity = new com.tencent.mm.ui.LauncherUI();
        final com.tencent.mm.ui.conversation.ConversationListView list =
                new com.tencent.mm.ui.conversation.ConversationListView(activity);
        final List<Throwable> errors = new ArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final ConfigSchema schema = ConfigSchema.standard();
        final FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
        final Map<String, Object> values = new HashMap<>(schema.defaults());
        final HostRecoverySignals recovery;
        FeatureContext context;
        Run() {
            activity.application = app;
            ((ViewGroup) activity.getWindow().getDecorView()).addView(list);
            recovery = HostRecoverySignals.open(app, () -> false, () -> { });
            recovery.onActivityResumed(activity);
            register(ID, feature -> { context = feature; HomeCapsuleFeature.install(feature, app); });
        }
        void register(String id, FeatureRegistry.Installer installer) {
            registry.register(FeatureDefinitions.all().stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow(), installer);
        }
        void apply(boolean enabled) { values.put(HomeCapsuleSettings.ENABLED.id(), enabled); flush(); }
        void flush() { for (int i = 0; i < 3; i++) { registry.apply(values, 3180L); Handler.drain(); } }
        View row() {
            View row = new android.widget.LinearLayout(activity);
            row.setId(ROW); row.layout(0, 0, 400, 80);
            row.setBackground(new ColorDrawable(0xffeeeeee));
            return row;
        }
        Object invoke(Method method, Object receiver, Object[] args, java.util.concurrent.Callable<Object> nativeBody) throws Throwable {
            int[] calls = {0}; Object[] result = {null}; Throwable[] failure = {null};
            var chain = (XposedInterface.Chain) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{XposedInterface.Chain.class}, (self, operation, parameters) -> switch (operation.getName()) {
                        case "getThisObject" -> receiver;
                        case "getArgs" -> Arrays.asList(args);
                        case "proceed", "proceedWith" -> { check(++calls[0] == 1, "host at most once"); yield nativeBody.call(); }
                        default -> throw new AssertionError(operation);
                    });
            var hook = nativeHooks.get(method);
            check(hook != null, "physical hook installed " + method);
            ui(() -> { try { result[0] = hook.intercept(chain); } catch (Throwable error) { failure[0] = error; } });
            check(calls[0] == 1, "native executed once");
            if (failure[0] != null) throw failure[0];
            return result[0];
        }
        void bind(String name, View row) throws Throwable {
            check(invoke(binding(name), Class.forName(name).getConstructor().newInstance(),
                    new Object[]{0, row, list}, () -> row) == row, "same native row and result");
        }
        void healthy() { for (Throwable error : errors) error.printStackTrace(); check(errors.isEmpty(), "no errors: " + errors); check(context.isActive(), "active generation"); }
        @Override public void close() throws Exception {
            failTarget = null; failUnhookTarget = null;
            registry.close(); Handler.drain(); registry.close(); Handler.drain(); registry.close();
            recovery.close(); services.close(); released(services);
            check(budget(services, RuntimeServices.class, "cacheBytes") == 0, "all cache reservations released");
        }
    }
    private static void repeatAndRestore() throws Throwable {
        for (String name : List.of("jo5.y0", "com.tencent.mm.ui.conversation.o2")) try (Run run = new Run()) {
            View row = run.row(); Object nativeTag = new Object(); row.setTag(nativeTag);
            var original = row.getBackground(); var originalOutline = row.getOutlineProvider();
            for (int round = 0; round < 24; round++) {
                run.apply(true); run.healthy(); run.bind(name, row);
                Object state = row.getTag(TAG); int invalidations = row.outlineInvalidations;
                for (int bind = 0; bind < 80; bind++) run.bind(name, row);
                check(row.getTag(TAG) == state, "reuse row state without per-bind allocation");
                check(row.outlineInvalidations == invalidations, "no redundant invalidation on stable bindings");
                check(row.getTag() == nativeTag && row.getBackground() == original, "native holder and background untouched");
                check(row.getClipToOutline() && row.getOverlay().drawables.size() == 1 && row.layouts.size() == 1, "one outline/overlay/listener");
                Outline outline = new Outline(); row.getOutlineProvider().getOutline(row, outline);
                Rect rect = new Rect(); outline.getRect(rect);
                check(rect.left == 8 && rect.top == 4 && rect.right == 392 && rect.bottom == 76, "dp insets expose gaps");
                check(outline.getRadius() == 24, "large rounded capsule");
                var late = row.layouts.iterator().next();
                run.apply(false);
                check(!row.getClipToOutline() && row.getOutlineProvider() == originalOutline, "native clipping restored");
                check(row.getOverlay().drawables.isEmpty() && row.layouts.isEmpty() && row.getTag(TAG) == null, "row resources removed");
                int count = row.outlineInvalidations;
                late.onLayoutChange(row, 0, 0, 800, 160, 0, 0, 400, 80);
                check(row.outlineInvalidations == count, "late layout cannot revive old generation");
            }
            check(run.errors.isEmpty(), "no errors after repeated close");
        }
        System.out.println("PASS two native bindings, 48 enable/disable cycles, 3888 binds, idempotence and restoration");
    }
    private static void exactScopeAndForeignWrites() throws Throwable {
        try (Run run = new Run()) {
            run.apply(true);
            View header = run.row(); header.setId(999); run.bind("jo5.y0", header);
            check(header.getTag(TAG) == null && header.getOverlay().drawables.isEmpty(), "non-conversation/header excluded");
            View row = run.row(); run.bind("jo5.y0", row);
            var external = new ColorDrawable(0xff654321); row.setBackground(external);
            row.setPadding(3, 4, 5, 6); row.setAlpha(.5f); row.setTranslationX(7);
            ViewOutlineProvider foreign = new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, 1, 1, 0); }
            };
            row.setOutlineProvider(foreign); row.setClipToOutline(false);
            run.apply(false);
            check(row.getBackground() == external && row.getPaddingLeft() == 3 && row.getPaddingBottom() == 6, "later background and geometry preserved");
            check(row.getOutlineProvider() == foreign && !row.getClipToOutline(), "later foreign outline not undone");
            check(row.getAlpha() == .5f && row.getTranslationX() == 7, "native animation untouched");
        }
        System.out.println("PASS exact row/header scope and foreign background/geometry/outline compare-restore");
    }
    private static void replayAndFailure() throws Throwable {
        try (Run run = new Run()) {
            View row = run.row(); run.list.addView(row);
            run.apply(true);
            check(row.getTag(TAG) != null, "already attached rows caught up on install");
            run.healthy();
            row.getOverlay().failRemove = true;
            run.apply(false);
            check(budget(run.services, RuntimeServices.class, "cacheBytes") == HomeCapsuleSettings.STATE_BYTES, "failed cleanup retains cache weight");
            check(row.getTag(TAG) != null, "failed restore obligation retained");
            row.getOverlay().failRemove = false; run.flush();
            check(row.getTag(TAG) == null && budget(run.services, RuntimeServices.class, "cacheBytes") == 0, "explicit retry releases debt");
            run.errors.clear(); run.apply(true); run.healthy();
        }
        try (Run run = new Run()) {
            failTarget = binding("com.tencent.mm.ui.conversation.o2"); run.apply(true);
            check(!run.context.isActive(), "partial installation invalidated");
            check(!nativeHooks.containsKey(binding("jo5.y0")), "earlier hook rolled back");
            failTarget = null; run.errors.clear(); run.apply(true); run.healthy();
        }
        System.out.println("PASS late install/cached rows, partial install rollback and cleanup-debt/re-enable recovery");
    }
    private static void capacity() throws Throwable {
        try (Run run = new Run()) {
            run.apply(true);
            List<View> retained = new ArrayList<>();
            for (int i = 0; i < HomeCapsuleSettings.MAX_ROWS; i++) {
                View row = run.row(); retained.add(row); run.bind("jo5.y0", row);
            }
            check(run.context.isActive(), "exactly full row budget accepted");
            View rejected = run.row(); run.bind("jo5.y0", rejected);
            check(!run.context.isActive() && rejected.getTag(TAG) == null, "overflow rejects before mutation, fails closed");
            for (View row : retained) check(row.getTag(TAG) == null && row.getOverlay().drawables.isEmpty(), "previous rows rolled back independently");
        }
        System.out.println("PASS 128-row boundary, overflow refusal and rollback; no live-state eviction");
    }
    private static void listCapacityAndScope() throws Throwable {
        try (Run run = new Run()) {
            run.apply(true);
            Method target = binding("jo5.y0");
            Object adapter = Class.forName("jo5.y0").getConstructor().newInstance();
            View ignored = run.row();
            var ordinary = new android.widget.ListView(run.activity);
            run.invoke(target, adapter, new Object[]{0, ignored, ordinary}, () -> ignored);
            check(ignored.getTag(TAG) == null, "ordinary lists excluded");
            var foreign = new com.tencent.mm.ui.conversation.ConversationListView(new android.app.Activity());
            run.invoke(target, adapter, new Object[]{0, ignored, foreign}, () -> ignored);
            check(ignored.getTag(TAG) == null, "non-Launcher lists excluded");
            View folder = run.row(); folder.setId(0x7f0a16a9);
            run.bind("jo5.y0", folder);
            check(folder.getTag(TAG) != null, "native folder root supported");
            var second = new com.tencent.mm.ui.conversation.ConversationListView(
                    new android.content.ContextWrapper(run.activity));
            View secondRow = run.row();
            run.invoke(target, adapter, new Object[]{0, secondRow, second}, () -> secondRow);
            check(secondRow.getTag(TAG) != null, "second Launcher list with wrapped context accepted");
            run.healthy();
            var third = new com.tencent.mm.ui.conversation.ConversationListView(run.activity);
            View rejected = run.row();
            run.invoke(target, adapter, new Object[]{0, rejected, third}, () -> rejected);
            check(!run.context.isActive() && rejected.getTag(TAG) == null, "third live list refused before decoration");
            check(folder.getTag(TAG) == null && secondRow.getTag(TAG) == null, "both lists rolled back on overflow");
        }
        try (Run run = new Run()) {
            run.apply(true);
            Method target = binding("jo5.y0");
            var expected = new IllegalStateException("synthetic native failure");
            try {
                run.invoke(target, new jo5.y0(), new Object[]{0, run.row(), run.list}, () -> { throw expected; });
                throw new AssertionError("native exception was swallowed");
            } catch (IllegalStateException actual) {
                check(actual == expected, "native exception identity preserved");
            }
            run.healthy();
        }
        System.out.println("PASS two-list boundary/third refusal, exact Launcher scope, folder rows and native exception identity");
    }
    private static Object field(Object value, String name) throws Exception {
        Field member = value.getClass().getDeclaredField(name); member.setAccessible(true); return member.get(value);
    }
    private static void shadowAndGlass() throws Throwable {
        for (boolean glass : new boolean[]{false, true}) for (int level = 0; level <= 4; level++) try (Run run = new Run()) {
            run.values.put(HomeCapsuleSettings.GLASS.id(), glass);
            run.values.put(HomeCapsuleSettings.SHADOW.id(), level);
            View row = run.row(); row.setElevation(3f);
            for (int round = 0; round < 24; round++) {
                run.apply(true); run.bind("jo5.y0", row);
                check(row.getElevation() == 3f + level * 2, "native baseline plus configured shadow, no accumulation");
                Object state = row.getTag(TAG), border = field(state, "border");
                Object lighting = field(border, "lighting");
                check((lighting != null) == glass, "glass independent from shadow");
                for (int bind = 0; bind < 12; bind++) {
                    run.bind("jo5.y0", row);
                    ((android.graphics.drawable.Drawable) border).draw(new android.graphics.Canvas());
                }
                check(field(border, "lighting") == lighting, "stable binding/draw reuses gradient");
                row.layout(0, 0, 800, 160);
                ui(() -> row.layouts.forEach(listener -> listener.onLayoutChange(row, 0, 0, 800, 160, 0, 0, 400, 80)));
                check(!glass || field(border, "lighting") != lighting, "geometry updates cached shader once");
                row.layout(0, 0, 400, 80);
                ui(() -> row.layouts.forEach(listener -> listener.onLayoutChange(row, 0, 0, 400, 80, 0, 0, 800, 160)));
                run.apply(false);
                check(row.getElevation() == 3f, "disable restores native elevation");
            }
            run.apply(true); run.bind("jo5.y0", row);
            row.setElevation(19f); run.apply(false);
            check(row.getElevation() == 19f, "foreign late elevation preserved on close");
            row.setElevation(3f); run.apply(true); run.bind("jo5.y0", row);
            row.setElevation(17f); run.bind("jo5.y0", row);
            check(row.getElevation() == 17f + level * 2, "native rebound elevation becomes new baseline");
            run.apply(false); check(row.getElevation() == 17f, "rebound baseline restored");
            check(run.errors.isEmpty(), "no shadow/glass errors after disable");
        }
        try (Run run = new Run()) {
            View row = run.row(); run.apply(true); run.bind("jo5.y0", row);
            Object old = row.getTag(TAG);
            run.values.put(HomeCapsuleSettings.SHADOW.id(), 4);
            run.values.put(HomeCapsuleSettings.GLASS.id(), true); run.flush();
            run.bind("jo5.y0", row);
            check(row.getTag(TAG) != old && row.getElevation() == 8f, "configuration replaces generation without Z stacking");
            check(field(field(row.getTag(TAG), "border"), "lighting") != null, "new generation glass active");
        }
        System.out.println("PASS all shadow/glass modes, 240 toggles, native/foreign Z, shader reuse/resize and config restart");
    }
    private static void sharing() throws Throwable {
        for (String name : List.of("jo5.y0", "com.tencent.mm.ui.conversation.o2")) {
            Method target = binding(name);
            for (String other : List.of("home_extension", "four_page_immersive", "home_text_color")) {
                if (!SharedHomeSurfaceTargets.accepts(target, other)) continue;
                for (boolean capsuleFirst : new boolean[]{true, false}) for (boolean closeCapsuleFirst : new boolean[]{true, false}) {
                    try (Run run = new Run()) {
                        int[] callbacks = {0};
                        var key = FeatureDefinitions.all().stream().filter(d -> d.id().equals(other)).findFirst().orElseThrow().enabled();
                        run.register(other, ctx -> ctx.modify(target, call -> { Object result = call.proceed(); callbacks[0]++; return result; }));
                        run.values.put(key.id(), !capsuleFirst); run.apply(capsuleFirst);
                        run.values.put(key.id(), true); run.apply(true);
                        View row = run.row();
                        for (int i = 0; i < 24; i++) run.bind(name, row);
                        check(callbacks[0] == 24, "other subscription runs once per native bind");
                        if (closeCapsuleFirst) run.apply(false);
                        else { run.values.put(key.id(), false); run.flush(); }
                        int before = callbacks[0]; run.bind(name, row);
                        check(callbacks[0] == before + (closeCapsuleFirst ? 1 : 0), "independent close retains other owner");
                        check((row.getTag(TAG) == null) == closeCapsuleFirst, "only closed capsule style is removed");
                    }
                }
            }
        }
        check(!SharedHomeSurfaceTargets.accepts(View.class.getDeclaredMethod("setVisibility", int.class), ID), "no wildcard visibility admission");
        System.out.println("PASS every directly admitted home-binding consumer, both enable/close orders, native once and independent subscriptions");
    }
    public static void main(String[] args) throws Throwable {
        repeatAndRestore(); exactScopeAndForeignWrites(); replayAndFailure(); capacity(); listCapacityAndScope(); shadowAndGlass(); sharing();
        System.out.println("PASS homepage capsule " + assertions + " assertions; ART/pixels/long-term performance unverified");
    }
}
