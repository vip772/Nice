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
        final boolean realDefinition;
        FeatureContext context;
        Run() { this(false); }
        Run(boolean realDefinition) {
            this.realDefinition = realDefinition;
            activity.application = app;
            ((ViewGroup) activity.getWindow().getDecorView()).addView(list);
            recovery = HostRecoverySignals.open(app, () -> false, () -> { });
            recovery.onActivityResumed(activity);
            register(ID, feature -> { context = feature; HomeCapsuleFeature.install(feature, app); });
        }
        void register(String id, FeatureRegistry.Installer installer) {
            var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
            if (id.equals(ID) && !realDefinition) definition = definition.withRequirements(FeatureRequirements.required("Explicit capsule fixture", com.nice.mm.core.host.HostCapability.HOME_CAPSULE_LIST));
            registry.register(definition, installer);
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
            Object adapter = Class.forName(name).getConstructor().newInstance();
            if (adapter instanceof jo5.y0 current && values.get(HomeCapsuleSettings.STYLE.id()).equals(HomeCapsuleSettings.CARD))
                current.q.d.add(new jo5.z(false));
            check(invoke(binding(name), adapter,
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
                check(row.getElevation() == 3f, "shadow never changes native elevation");
                Object state = row.getTag(TAG), border = field(state, "border");
                check(run.list.getOverlay().drawables.size() == (level == 0 ? 0 : 1), "zero shadow has no external overlay; other modes own exactly one");
                int shadowAdds = run.list.getOverlay().adds;
                Object lighting = field(border, "lighting");
                check((lighting != null) == glass, "glass independent from shadow");
                for (int bind = 0; bind < 12; bind++) {
                    run.bind("jo5.y0", row);
                    ((android.graphics.drawable.Drawable) border).draw(new android.graphics.Canvas());
                }
                check(field(border, "lighting") == lighting, "stable binding/draw reuses gradient");
                check(run.list.getOverlay().adds == shadowAdds, "stable bindings never reattach external shadow");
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
            check(row.getElevation() == 17f, "native rebound elevation stays untouched");
            run.apply(false); check(row.getElevation() == 17f, "rebound baseline restored");
            check(run.errors.isEmpty(), "no shadow/glass errors after disable");
        }
        try (Run run = new Run()) {
            View row = run.row(); run.apply(true); run.bind("jo5.y0", row);
            Object old = row.getTag(TAG);
            run.values.put(HomeCapsuleSettings.SHADOW.id(), 4);
            run.values.put(HomeCapsuleSettings.GLASS.id(), true); run.flush();
            run.bind("jo5.y0", row);
            check(row.getTag(TAG) != old && row.getElevation() == 0f, "configuration replaces generation without changing native Z");
            check(field(field(row.getTag(TAG), "border"), "lighting") != null, "new generation glass active");
        }
        System.out.println("PASS all shadow/glass modes, 240 toggles, native/foreign Z, shader reuse/resize and config restart");
    }
    private static void transparentComposition() throws Throwable {
        try (Run run = new Run()) {
            View row = run.row(); row.setBackground(null); row.setElevation(3f); row.setTranslationZ(2f);
            run.list.addView(row); run.apply(true); run.bind("jo5.y0", row);
            check(row.getElevation() == 3f && row.getTranslationZ() == 2f,
                    "shadow must not change native Z or reorder transparent rows");
            Outline outline = new Outline(); row.getOutlineProvider().getOutline(row, outline);
            check(outline.getAlpha() == 0f, "transparent content is never declared opaque to HWUI");
            var shadow = (android.graphics.drawable.Drawable) field(row.getTag(TAG), "shadow");
            check(run.list.getOverlay().drawables.contains(shadow), "external shadow owned by exact target list");
            int shadowAdds = run.list.getOverlay().adds;
            run.list.layout(0, 0, 600, 900); run.bind("jo5.y0", row);
            check(shadow.getBounds().right == 600 && shadow.getBounds().bottom == 900,
                    "same-list viewport resize refreshes shadow bounds even when row geometry is unchanged");
            check(run.list.getOverlay().adds == shadowAdds, "viewport resize never reattaches an existing shadow");
            var canvas = new android.graphics.Canvas(); shadow.draw(canvas);
            check(canvas.rounds > 0 && canvas.rounds <= 6 && canvas.exclusions == 1,
                    "bounded soft-edge drawing explicitly excludes transparent capsule interior");
            check(canvas.excluded.left == 8 && canvas.excluded.top == 4 && canvas.excluded.right == 392
                    && canvas.excluded.bottom == 76, "shadow exclusion equals actual capsule outline");
            check(canvas.saves == canvas.restores, "clip/translation isolated from native content");
            row.layout(0, 210, 400, 290); row.setTranslationX(7f); row.setTranslationY(3f);
            canvas = new android.graphics.Canvas(); shadow.draw(canvas);
            check(canvas.tx == 7f && canvas.ty == 213f, "ordinary scroll/swipe uses current row position without polling");
            row.setVisibility(View.INVISIBLE); canvas = new android.graphics.Canvas(); shadow.draw(canvas);
            check(canvas.rounds == 0, "hidden row cannot leave shadow behind");
            row.setVisibility(View.VISIBLE); run.list.removeView(row); canvas = new android.graphics.Canvas(); shadow.draw(canvas);
            check(canvas.rounds == 0, "recycled/detached row stops drawing without rebind");
            run.list.addView(row);
            int[] closeInvalidations = {0};
            shadow.setCallback(new android.graphics.drawable.Drawable.Callback() {
                @Override public void invalidateDrawable(android.graphics.drawable.Drawable changed) { closeInvalidations[0]++; }
            });
            run.list.getOverlay().failRemove = true; run.apply(false);
            check(closeInvalidations[0] > 0, "closing invalidates recorded overlay commands even when removal fails");
            check(budget(run.services, RuntimeServices.class, "cacheBytes") == HomeCapsuleSettings.STATE_BYTES,
                    "external shadow removal debt retains original budget");
            canvas = new android.graphics.Canvas(); shadow.draw(canvas);
            check(canvas.rounds == 0, "stopped shadow stays hidden even if overlay removal fails");
            run.list.getOverlay().failRemove = false; run.flush();
            check(run.list.getOverlay().drawables.isEmpty() && row.getTag(TAG) == null, "explicit cleanup retry releases external overlay");
            check(row.getElevation() == 3f && row.getTranslationZ() == 2f, "close leaves original Z unchanged");
        }
        try (Run run = new Run()) {
            run.apply(true); run.list.getOverlay().failAddAfterAdd = true;
            View row = run.row(); run.bind("jo5.y0", row);
            check(!run.context.isActive() && run.list.getOverlay().drawables.isEmpty(),
                    "partial external-overlay add rolls back after mutation");
            run.list.getOverlay().failAddAfterAdd = false; run.errors.clear(); run.apply(true); run.healthy();
        }
        try (Run run = new Run()) {
            run.apply(true); View row = run.row(); run.list.addView(row); run.bind("jo5.y0", row);
            var shadow = (android.graphics.drawable.Drawable) field(row.getTag(TAG), "shadow");
            var second = new com.tencent.mm.ui.conversation.ConversationListView(run.activity);
            run.invoke(binding("jo5.y0"), new jo5.y0(), new Object[]{0,row,second}, () -> row);
            check(run.list.getOverlay().drawables.isEmpty() && second.getOverlay().drawables.contains(shadow),
                    "row migration retires exact former list overlay before new attachment");
            run.list.removeView(row); second.addView(row);
            var canvas = new android.graphics.Canvas(); shadow.draw(canvas);
            check(canvas.rounds > 0, "migrated row uses only new list owner");
        }
        try (Run run = new Run()) {
            run.apply(true);
            java.util.List<android.graphics.drawable.Drawable> orphaned = new java.util.ArrayList<>();
            Object owner = null;
            for (int i = 0; i < HomeCapsuleSettings.MAX_ROWS; i++) {
                View row = run.row(); run.bind("jo5.y0", row);
                Object state = row.getTag(TAG);
                owner = ((java.lang.ref.WeakReference<?>) field(state, "owner")).get();
                var shadow = (android.graphics.drawable.Drawable) field(state, "shadow"); orphaned.add(shadow);
                ((java.lang.ref.WeakReference<?>) field(shadow, "row")).clear();
            }
            // Explicit weak-index expiry boundary, not a GC timing or device-memory measurement.
            ((java.util.Map<?,?>) field(owner, "rows")).clear();
            check(run.list.getOverlay().drawables.size() == HomeCapsuleSettings.MAX_ROWS, "orphan overlays still consume exact capacity");
            View next = run.row(); run.bind("jo5.y0", next);
            check(run.context.isActive() && run.list.getOverlay().drawables.size() == 1,
                    "capacity admission retires expired external overlays before accepting a new row");
            run.apply(false);
            check(run.list.getOverlay().drawables.isEmpty(), "close removes orphan and live overlays without requiring row references");
        }
        System.out.println("PASS transparent outline/unchanged native Z, exterior-only shadow, scroll/recycle, migration, partial-add rollback and retained cleanup debt");
    }
    private static void sharing() throws Throwable {
        sharingStyle(HomeCapsuleSettings.CAPSULE);
        sharingStyle(HomeCapsuleSettings.CARD);
    }
    private static void sharingStyle(int style) throws Throwable {
        for (String name : List.of("jo5.y0", "com.tencent.mm.ui.conversation.o2")) {
            if (style == HomeCapsuleSettings.CARD && !name.equals("jo5.y0")) continue;
            Method target = binding(name);
            for (String other : List.of("home_extension", "four_page_immersive", "home_text_color")) {
                if (!SharedHomeSurfaceTargets.accepts(target, other)) continue;
                for (boolean capsuleFirst : new boolean[]{true, false}) for (boolean closeCapsuleFirst : new boolean[]{true, false}) {
                    try (Run run = new Run()) {
                        run.values.put(HomeCapsuleSettings.STYLE.id(), style);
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
    private static void continuousCardEdges() throws Throwable {
        // Inspect the actual draw commands, not only the interior exclusion/Outline.
        // These are geometry assertions, not Android/GPU pixel acceptance.
        for (boolean glass : new boolean[]{false, true})
                for (float density : new float[]{.75f, 1f, 1.25f, 2.75f, 3.5f})
                for (int strength = 0; strength <= 4; strength++) {
            try (Run run = new Run()) {
                jo5.y0 adapter = new jo5.y0();
                for (boolean pinned : new boolean[]{true, true, true, false, false, false, true})
                    adapter.q.d.add(new jo5.z(pinned));
                run.list.setAdapter(adapter);
                run.values.put(HomeCapsuleSettings.STYLE.id(), HomeCapsuleSettings.CARD);
                run.values.put(HomeCapsuleSettings.SHADOW.id(), strength);
                run.values.put(HomeCapsuleSettings.GLASS.id(), glass);
                run.apply(true);
                View row = run.row();
                row.getResources().getDisplayMetrics().density = density;
                run.list.addView(row);
                run.list.layout(0, 0, Math.round(400 * density), Math.round(1200 * density));
                int previousHeight = 0;
                for (int i = 0; i < 7; i++) {
                    int height = Math.round((i % 2 == 0 ? 80 : 96) * density);
                    row.layout(0, previousHeight, Math.round(400 * density), previousHeight + height);
                    previousHeight += height;
                    run.invoke(binding("jo5.y0"), adapter, new Object[]{i, row, run.list}, () -> row);
                    boolean first = i == 0 || i == 3 || i == 6;
                    boolean last = i == 2 || i == 5 || i == 6;
                    Object state = row.getTag(TAG);
                    var border = (android.graphics.drawable.Drawable) field(state, "border");
                    var borderCanvas = new android.graphics.Canvas(); border.draw(borderCanvas);
                    check(borderCanvas.roundRects.size() == (glass ? 3 : 1), "bounded border/glass draw count");
                    for (float[] shape : borderCanvas.roundRects) {
                        if (!first) check(shape[1] + shape[4] <= .001f, "joined border has no top rounded-cap break");
                        if (!last) check(shape[3] - shape[4] >= height - .001f, "joined border has no bottom rounded-cap break");
                    }
                    Object lighting = field(border, "lighting");
                    if (glass) {
                        var gradient = (android.graphics.LinearGradient) lighting;
                        if (first && last) check(gradient.x0 == gradient.x1 && gradient.y0 < gradient.y1,
                                "single-row/capsule retains accepted vertical glass optics");
                        else check(gradient.y0 == gradient.y1 && gradient.x0 < gradient.x1,
                                "joined card glass does not restart vertical brightness at each row seam");
                    }
                    var shadow = (android.graphics.drawable.Drawable) field(state, "shadow");
                    if (shadow != null) {
                        var canvas = new android.graphics.Canvas(); shadow.draw(canvas);
                        check(canvas.roundRects.size() == 6 && canvas.exclusions == 1, "six exterior-only shadow layers");
                        for (float[] shape : canvas.roundRects) {
                            if (!first) check(shape[1] + shape[4] <= .001f,
                                    "joined shadow top arc must be outside the row, including offset");
                            if (!last) check(shape[3] - shape[4] >= height - .001f,
                                    "joined shadow bottom arc must be outside the row");
                            if (first) check(shape[1] + shape[4] > 0, "real group head remains rounded/inset");
                            if (last) check(shape[3] - shape[4] < height, "real group tail remains rounded/inset");
                        }
                    }
                    check(field(border, "lighting") == lighting, "draw never recreates glass shader");
                }
                run.healthy();
            }
        }
        System.out.println("PASS card side-edge draw commands: both groups/head/middle/tail/single, unequal heights, five densities, five shadow levels and both glass states; not GPU pixels");
    }

    private static void cardGroups() throws Throwable {
        for (boolean top : new boolean[]{false, true}) for (int count : new int[]{1, 2, 8}) {
            try (Run run = new Run()) {
                jo5.y0 adapter = new jo5.y0();
                for (int i = 0; i < count; i++) adapter.q.d.add(new jo5.z(top));
                run.list.setAdapter(adapter);
                run.values.put(HomeCapsuleSettings.STYLE.id(), HomeCapsuleSettings.CARD);
                run.apply(true);
                for (int i = 0; i < count; i++) {
                    View row = run.row(); run.list.addView(row);
                    run.invoke(binding("jo5.y0"), adapter, new Object[]{i, row, run.list}, () -> row);
                    Outline o = new Outline(); Rect rect = new Rect(); row.getOutlineProvider().getOutline(row, o); o.getRect(rect);
                    check((rect.top == 4) == (i == 0), "one real group head, independent of pin class");
                    check((rect.bottom == 76) == (i + 1 == count), "one real group tail");
                    check(o.getAlpha() == 0 && row.getElevation() == 0, "card preserves transparent composition/native Z");
                }
                run.healthy();
            }
        }
        for (int strength = 0; strength <= 4; strength++) for (boolean glass : new boolean[]{false, true}) {
            try (Run run = new Run()) {
                jo5.y0 adapter = new jo5.y0();
                for (boolean pinned : new boolean[]{true, true, false, false, false}) adapter.q.d.add(new jo5.z(pinned));
                run.list.setAdapter(adapter);
                run.values.put(HomeCapsuleSettings.STYLE.id(), HomeCapsuleSettings.CARD);
                run.values.put(HomeCapsuleSettings.SHADOW.id(), strength);
                run.values.put(HomeCapsuleSettings.GLASS.id(), glass);
                View row = run.row(); row.layout(0, 80, 400, 160); run.list.addView(row);
                run.apply(true);
                for (int round = 0; round < 24; round++) {
                    for (int i = 0; i < adapter.q.d.size(); i++) {
                        run.invoke(binding("jo5.y0"), adapter, new Object[]{i, row, run.list}, () -> row);
                        Outline o = new Outline(); Rect rect = new Rect(); row.getOutlineProvider().getOutline(row, o); o.getRect(rect);
                        check((rect.top == 4) == (i == 0 || i == 2), "top at actual pin transition, not recycled visible head");
                        check((rect.bottom == 76) == (i == 1 || i == 4), "tail at actual transition/end");
                        check(row.getBackground() instanceof ColorDrawable && row.getTag() == null, "native background and holder preserved");
                        Object state = row.getTag(TAG);
                        var shadow = (android.graphics.drawable.Drawable) field(state, "shadow");
                        check((shadow != null) == (strength > 0), "shared shadow setting");
                        if (shadow != null) {
                            var canvas = new android.graphics.Canvas(); shadow.draw(canvas);
                            check(canvas.exclusions == 1 && canvas.rounds == 6, "same exterior-only bounded drawing");
                            check((canvas.excluded.top == 4) == (i == 0 || i == 2), "shadow matches group head");
                            check((canvas.excluded.bottom == 76) == (i == 1 || i == 4), "shadow matches group tail");
                        }
                        check((field(field(state, "border"), "lighting") != null) == glass, "shared glass setting");
                        int shaders = android.graphics.LinearGradient.created;
                        run.invoke(binding("jo5.y0"), adapter, new Object[]{i, row, run.list}, () -> row);
                        check(shaders == android.graphics.LinearGradient.created, "stable card bind allocates no shader");
                    }
                    run.values.put(HomeCapsuleSettings.STYLE.id(), HomeCapsuleSettings.CAPSULE); run.flush();
                    run.invoke(binding("jo5.y0"), adapter, new Object[]{3, row, run.list}, () -> row);
                    Outline o = new Outline(); Rect rect = new Rect(); row.getOutlineProvider().getOutline(row, o); o.getRect(rect);
                    check(rect.top == 4 && rect.bottom == 76, "switch restores accepted individual capsule");
                    run.values.put(HomeCapsuleSettings.STYLE.id(), HomeCapsuleSettings.CARD); run.flush();
                }
                // Header offsets and a viewport starting in a group must not create false corners.
                run.list.first = 5;
                android.widget.HeaderViewListAdapter wrapper = new android.widget.HeaderViewListAdapter(adapter);
                wrapper.headers = 2; run.list.setAdapter(wrapper);
                run.apply(false); run.apply(true);
                Outline o = new Outline(); Rect rect = new Rect(); row.getOutlineProvider().getOutline(row, o); o.getRect(rect);
                check(rect.top < 0 && rect.bottom > 80, "replay unwraps native headers and retains offscreen group continuation");
                adapter.q.d.set(3, new jo5.z(true));
                run.invoke(binding("jo5.y0"), adapter, new Object[]{3, row, run.list}, () -> row);
                row.getOutlineProvider().getOutline(row, o); o.getRect(rect);
                check(rect.top == 4 && rect.bottom == 76, "native changed pin states read fresh, no stale classification cache");
                run.healthy();
            }
        }
        try (Run run = new Run()) {
            var legacy = new com.tencent.mm.ui.conversation.o2();
            var adapter = new jo5.y0();
            var row = run.row();
            run.list.addView(row);
            run.list.setAdapter(legacy);
            run.values.put(HomeCapsuleSettings.STYLE.id(), HomeCapsuleSettings.CARD);
            run.apply(true);
            run.bind("com.tencent.mm.ui.conversation.o2", row);
            check(row.getTag(TAG) == null && run.list.getOverlay().drawables.isEmpty(),
                    "unsupported adapter is native without invoking its data source");
            run.healthy();

            run.apply(false);
            run.list.setAdapter(adapter);
            run.list.first = 8;
            run.apply(true); // Existing children can still expose old positions while the next snapshot is empty.
            var outline = new Outline(); var rect = new Rect();
            row.getOutlineProvider().getOutline(row, outline); outline.getRect(rect);
            check(rect.top == 4 && rect.bottom == 76, "transient visible position uses a complete standalone card");
            run.healthy();
            adapter.q.d.addAll(List.of(new jo5.z(true), new jo5.z(true)));
            run.invoke(binding("jo5.y0"), adapter, new Object[]{0, row, run.list}, () -> row);
            row.getOutlineProvider().getOutline(row, outline); outline.getRect(rect);
            check(rect.top == 4 && rect.bottom > 80, "the next valid native bind restores the verified group");
            run.bind("com.tencent.mm.ui.conversation.o2", row);
            check(row.getTag(TAG) == null && run.list.getOverlay().drawables.isEmpty(),
                    "a recycled row on the legacy path releases only the owned card");
            run.healthy();
        }
        System.out.println("PASS card actual groups, header offsets, transient snapshot, unsupported adapter isolation and unchanged capsule/glass");
    }
    private static void manifestAdmission() throws Throwable {
        var profile = com.nice.mm.core.host.HostProfile.V8078_3180;
        try (Run run = new Run(true)) {
            run.values.put(HomeCapsuleSettings.ENABLED.id(), true);
            run.registry.apply(run.values, com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(profile)); Handler.drain();
            run.healthy();
            View row = run.row(); run.bind("jo5.y0", row);
            check(row.getTag(TAG) != null, "Real definition and manifest execute capsule business");
            run.registry.close(); Handler.drain();
            check(row.getTag(TAG) == null && row.layouts.isEmpty(), "Manifest business releases native row state");
        }
        for (FeatureEnvironment denied : List.of(new FeatureEnvironment(profile, Set.of()),
                new FeatureEnvironment(com.nice.mm.core.host.HostProfile.UNKNOWN,
                        Set.of(com.nice.mm.core.host.HostCapability.HOME_CAPSULE_LIST)))) try (Run run = new Run(true)) {
            int before = nativeHooks.size();
            run.values.put(HomeCapsuleSettings.ENABLED.id(), true);
            run.registry.apply(run.values, denied); Handler.drain();
            check(nativeHooks.size() == before && run.context == null, "Missing capability and UNKNOWN refuse before installer or hooks");
            check(budget(run.services, RuntimeServices.class, "cacheBytes") == 0, "Denied capsule acquires zero state reservation");
        }
        System.out.println("PASS real definition/manifest business, missing-capability and UNKNOWN zero-install admission");
    }
    public static void main(String[] args) throws Throwable {
        manifestAdmission(); transparentComposition(); repeatAndRestore(); exactScopeAndForeignWrites(); replayAndFailure(); capacity(); listCapacityAndScope(); shadowAndGlass(); sharing(); cardGroups(); continuousCardEdges();
        System.out.println("PASS homepage capsule " + assertions + " assertions; ART/pixels/long-term performance unverified");
    }
}
