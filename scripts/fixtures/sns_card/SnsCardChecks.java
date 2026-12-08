package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import android.app.Application;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.features.snscard.SnsCardFeature;
import com.nice.mm.runtime.features.homecapsule.HomeCapsuleFeature;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import com.tencent.mm.plugin.sns.ui.improve.component.*;
import com.tencent.mm.plugin.sns.ui.improve.view.ImproveRecyclerView;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;

/** Executes real controller/owner/source/visuals. Native and Android bodies alone are doubles. */
public final class SnsCardChecks {
    private static final int TAG = 0x7e0f4e65, LIST_TAG = 0x7e0f4e66;
    private static final String ID = SnsCardSettings.ID;
    private static int assertions;
    private static void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
    private static void ui(Runnable action) { Looper.onMain(action); }
    private static Object field(Object value, String name) throws Exception {
        Field field = value.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(value);
    }
    static final class Run implements AutoCloseable {
        final Application app = new Application();
        final com.tencent.mm.plugin.sns.ui.improve.ImproveSnsTimelineUI activity =
                new com.tencent.mm.plugin.sns.ui.improve.ImproveSnsTimelineUI();
        final ImproveMainUIC main = new ImproveMainUIC();
        final y0 converter = new y0(main);
        final ImproveRecyclerView list = new ImproveRecyclerView(activity);
        final List<Throwable> errors = new ArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final ConfigSchema schema = ConfigSchema.standard();
        final FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
        final Map<String, Object> values = new HashMap<>(schema.defaults());
        final HostRecoverySignals recovery;
        final Method bind = y0.class.getDeclaredMethod("h", vv5.s0.class, vv5.c.class, int.class, int.class, boolean.class, List.class);
        final Method childAdded = ImproveRecyclerView.class.getDeclaredMethod("onViewAdded", View.class);
        final Method recycle = com.tencent.mm.view.recyclerview.WxRecyclerAdapter.class.getDeclaredMethod(
                "onViewRecycled", androidx.recyclerview.widget.k3.class);
        final Method committed = h2.class.getDeclaredMethod("q", zs3.s1.class);
        FeatureContext context;
        int observer;
        Run() throws Exception {
            activity.application = app;
            list.adapter = main.adapter; list.layout(0, 0, 400, 1800);
            ((ViewGroup) activity.getWindow().getDecorView()).addView(list);
            recovery = HostRecoverySignals.open(app, () -> false, () -> { });
            recovery.onActivityResumed(activity);
            register(ID, feature -> { context = feature; SnsCardFeature.install(feature, app); });
        }
        void register(String id, FeatureRegistry.Installer installer) {
            registry.register(FeatureDefinitions.all().stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow(), installer);
        }
        void flush() { for (int i = 0; i < 3; i++) { registry.apply(values, 3180L); Handler.drain(); } }
        void apply(boolean enabled) { values.put(SnsCardSettings.ENABLED.id(), enabled); flush(); }
        lk4.b item(String name) { return new lk4.b(name); }
        void data(vv5.c... items) { main.adapter.items(List.of(items)); }
        vv5.s0 cachedRow(vv5.c item, int position) {
            View row = new android.widget.LinearLayout(activity); row.layout(0, 100 * position, 400, 100 * position + 160);
            row.setBackground(new ColorDrawable(0xffeeeeee));
            vv5.s0 holder = new vv5.s0(row); holder.i = item; holder.m = list; holder.position = position + main.adapter.headers;
            list.holders.put(row, holder);
            return holder;
        }
        vv5.s0 row(vv5.c item, int position) {
            vv5.s0 holder = cachedRow(item, position);
            list.addView(holder.itemView);
            return holder;
        }
        void mount(ImproveRecyclerView parent, View row) throws Throwable {
            // ViewGroup has assigned the parent before it calls the Improve override.
            ui(() -> parent.addView(row));
            invoke(childAdded, parent, new Object[]{row}, () -> null);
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
            var hook = nativeHooks.get(method); check(hook != null, "physical hook " + method);
            ui(() -> { try { result[0] = hook.intercept(chain); } catch (Throwable error) { failure[0] = error; } });
            check(calls[0] == 1, "host executed once");
            if (failure[0] != null) throw failure[0];
            return result[0];
        }
        void bind(vv5.s0 holder, int position, vv5.c item) throws Throwable {
            invoke(bind, converter, new Object[]{holder, item, position, 1, false, null}, () -> {
                holder.i = item; holder.position = position + main.adapter.headers; return null;
            });
        }
        void commit() throws Throwable { invoke(committed, main.adapter, new Object[]{new zs3.s1()}, () -> { main.adapter.commits++; return null; }); Handler.drain(); }
        int edges(vv5.s0 holder) throws Exception { return (int) field(holder.itemView.getTag(TAG), "edges"); }
        void healthy() { for (Throwable e : errors) e.printStackTrace(); check(context.isActive() && errors.isEmpty(), "active without errors"); }
        @Override public void close() throws Exception {
            failTarget = null; failUnhookTarget = null;
            registry.close(); Handler.drain(); registry.close(); Handler.drain(); registry.close();
            recovery.close(); services.close(); released(services);
            check(budget(services, RuntimeServices.class, "cacheBytes") == 0, "all cache released");
        }
    }
    private static void groupingAndReuse() throws Throwable {
        try (Run run = new Run()) {
            lk4.b a = run.item("author-a"), a2 = run.item("author-a"), b = run.item("author-b"), a3 = run.item("author-a");
            run.data(a, a2, b, a3); run.main.adapter.headers = 2;
            vv5.s0 first = run.row(a, 0), second = run.row(a2, 1), third = run.row(b, 2), fourth = run.row(a3, 3);
            View cover = new View(run.activity); run.list.addView(cover);
            run.apply(true); run.healthy();
            check(run.edges(first) == 1 && run.edges(second) == 2, "same author continuous group");
            check(run.edges(third) == 3 && run.edges(fourth) == 3, "intervening author splits same name");
            check(cover.getTag(TAG) == null && cover.getOverlay().drawables.isEmpty(), "header untouched");
            Object state = first.itemView.getTag(TAG), background = first.itemView.getBackground();
            int invalidations = first.itemView.outlineInvalidations, overlays = run.list.getOverlay().adds;
            for (int i = 0; i < 300; i++) run.bind(first, 0, a);
            check(first.itemView.getTag(TAG) == state && first.itemView.outlineInvalidations == invalidations, "stable bind reuses state/outline");
            check(first.itemView.getBackground() == background && run.list.getOverlay().adds == overlays, "native background/overlay identity preserved");
            check(run.main.adapter.getData().size() == 4 && run.main.adapter.getData().get(1) == a2, "models and ordering unchanged");
            run.data(a, b, a2, a3); second.i = b; third.i = a2;
            run.commit();
            check(run.edges(first) == 3 && run.edges(second) == 3 && run.edges(third) == 1 && run.edges(fourth) == 2, "committed list change repaints unbound neighbours");
            first.itemView.layout(0, 0, 400, 400);
            ui(() -> first.itemView.layouts.forEach(l -> l.onLayoutChange(first.itemView, 0, 0, 400, 400, 0, 0, 400, 160)));
            Outline outline = new Outline(); first.itemView.getOutlineProvider().getOutline(first.itemView, outline); Rect rect = new Rect(); outline.getRect(rect);
            check(rect.bottom == 396 && outline.getRadius() == 24 && outline.getAlpha() == 0f, "expanded content geometry with transparent outline");
            var shadow = (android.graphics.drawable.Drawable) field(first.itemView.getTag(TAG), "shadow");
            var canvas = new android.graphics.Canvas(); shadow.draw(canvas);
            check(canvas.rounds == 6 && canvas.exclusions == 1 && canvas.saves == canvas.restores, "shared exterior-only six-layer shadow");
            for (int round = 0; round < 24; round++) {
                run.apply(false); check(first.itemView.getTag(TAG) == null && run.list.getOverlay().drawables.isEmpty(), "off restores");
                run.apply(true); check(first.itemView.getTag(TAG) != null, "hot-enable takes over existing rows");
            }
            run.healthy();
        }
    }
    private static void darkAppearanceTracksConfiguration() throws Throwable {
        android.graphics.Paint contract = new android.graphics.Paint();
        contract.setColor(0x38ffffff);
        check(contract.getAlpha() == 0x38, "Paint color includes alpha");
        contract.setAlpha(72);
        check(contract.getColor() == 0x48ffffff, "Paint setAlpha updates color alpha");
        contract.setColor(0xffffffff);
        check(contract.getAlpha() == 255, "Paint setColor resets the prior alpha");
        try (Run run = new Run()) {
            lk4.b item = run.item("author"); run.data(item);
            vv5.s0 row = run.row(item, 0);
            row.itemView.getResources().getConfiguration().uiMode = 0x20;
            run.apply(true); run.healthy();
            Drawable border = (Drawable) field(row.itemView.getTag(TAG), "border");
            Canvas firstFrame = draw(border);
            Canvas secondFrame = draw(border);
            int edgeAlpha = (Integer) field(border, "color") >>> 24;
            check(firstFrame.drawAlphas.equals(List.of(edgeAlpha, 179, 51))
                            && secondFrame.drawAlphas.equals(firstFrame.drawAlphas),
                    "dark mode retains bright-edge strength on each draw");
            check(firstFrame.drawWithShader.equals(List.of(false, false, false)),
                    "no directional fade along any side of the dark ring");
            float[] perimeter = firstFrame.roundRects.get(1), inner = firstFrame.roundRects.get(2);
            check(Arrays.equals(perimeter, firstFrame.roundRects.get(0))
                            && perimeter[0] < perimeter[2] && perimeter[1] < perimeter[3]
                            && perimeter[4] > 0f && perimeter[5] > 0f,
                    "the bright stroke follows the full rounded card perimeter");
            check(inner[0] > perimeter[0] && inner[1] > perimeter[1]
                            && inner[2] < perimeter[2] && inner[3] < perimeter[3],
                    "the second highlight stays inside all four edges");
            border.setAlpha(128);
            check(draw(border).drawAlphas.equals(List.of(Math.round(edgeAlpha * 128 / 255f), 90, 25)),
                    "Drawable alpha multiplies the edge and both ring strokes");
            border.setAlpha(0);
            check(draw(border).drawAlphas.equals(List.of(0, 0, 0)), "zero Drawable alpha hides every edge layer");
            border.setAlpha(255);
            check(draw(border).drawAlphas.equals(firstFrame.drawAlphas), "restoring alpha restores ring contrast");
            row.itemView.getResources().getConfiguration().uiMode = 0x10;
            run.bind(row, 0, item);
            check(draw(border).drawWithShader.equals(List.of(false)), "light mode retains the original non-glass edge");
            row.itemView.getResources().getConfiguration().uiMode = 0x20;
            run.bind(row, 0, item);
            check(draw(border).drawAlphas.equals(firstFrame.drawAlphas), "the existing row updates after switching back to dark");
        }
    }
    private static Canvas draw(Drawable drawable) {
        Canvas canvas = new Canvas();
        drawable.draw(canvas);
        return canvas;
    }
    private static void transientIdentityRecoversBeforeDraw() throws Throwable {
        try (Run run = new Run()) {
            lk4.b expected = run.item("author"), stale = run.item("author"), next = run.item("author");
            run.data(stale, next);
            vv5.s0 row = run.row(expected, 0);
            row.itemView.getResources().getConfiguration().uiMode = 0x20;
            run.apply(true); run.healthy();
            Object listState = run.list.getTag(LIST_TAG);
            ViewTreeObserver.OnPreDrawListener retry = (ViewTreeObserver.OnPreDrawListener) field(listState, "retryListener");
            Object state = row.itemView.getTag(TAG);
            Object border = field(state, "border");
            check(retry != null && run.edges(row) == 3 && row.itemView.getOverlay().drawables.contains(border),
                    "identity mismatch immediately shows a complete card for a known feed item");
            run.commit();
            check(field(listState, "retryListener") == retry && run.list.getViewTreeObserver().pre.size() == 1,
                    "repeated transient commits coalesce into the existing list callback");
            run.data(expected, next);
            check(retry.onPreDraw(), "recovery does not cancel the native frame");
            run.healthy();
            check(row.itemView.getTag(TAG) == state && run.edges(row) == 1
                            && row.itemView.getOverlay().drawables.contains(border),
                    "stable feed identity rejoins consecutive authors without losing the card");
            check(field(listState, "retryListener") == null && run.list.getViewTreeObserver().pre.isEmpty(),
                    "one-shot recovery listener is unregistered after execution");
        }
        try (Run run = new Run()) {
            lk4.b expected = run.item("author"), stale = run.item("author");
            run.data(stale);
            run.row(expected, 0);
            run.apply(true);
            Object listState = run.list.getTag(LIST_TAG);
            ViewTreeObserver.OnPreDrawListener cancelled = (ViewTreeObserver.OnPreDrawListener) field(listState, "retryListener");
            check(cancelled != null, "active list owns one bounded recovery callback");
            run.apply(false);
            check(run.list.getTag(LIST_TAG) == null && field(listState, "retryListener") == null,
                    "feature close removes pending pre-draw callback with list ownership");
            check(run.list.getViewTreeObserver().pre.isEmpty() && cancelled.onPreDraw(),
                    "close unregisters the callback and a late dispatch is inert");
            check(run.context != null && run.errors.isEmpty(), "pending callback cleanup remains isolated");
        }
        try (Run run = new Run()) {
            lk4.b expected = run.item("author"), stale = run.item("author");
            run.data(stale); run.row(expected, 0); run.apply(true);
            Object listState = run.list.getTag(LIST_TAG);
            ViewTreeObserver.OnPreDrawListener old = (ViewTreeObserver.OnPreDrawListener) field(listState, "retryListener");
            run.list.attached = false;
            ((View.OnAttachStateChangeListener) listState).onViewDetachedFromWindow(run.list);
            check(field(listState, "retryListener") == null && run.list.getViewTreeObserver().pre.isEmpty(),
                    "list detach releases the pending callback");
            run.list.attached = true;
            ((View.OnAttachStateChangeListener) listState).onViewAttachedToWindow(run.list);
            Handler.drain();
            ViewTreeObserver.OnPreDrawListener current = (ViewTreeObserver.OnPreDrawListener) field(listState, "retryListener");
            check(current != null && current != old, "reattach can own a fresh single recovery attempt");
            check(old.onPreDraw() && field(listState, "retryListener") == current,
                    "late dispatch from detached generation cannot clear the new callback");
            check(current.onPreDraw() && field(listState, "retryListener") == null,
                    "still-transient pre-draw does not schedule itself again");
            Handler.drain();
            check(run.list.getViewTreeObserver().pre.isEmpty(), "no polling listener remains after a transient retry");
            run.healthy();
        }
    }
    private static void cachedChildrenKeepCards() throws Throwable {
        try (Run run = new Run()) {
            lk4.b first = run.item("same"), second = run.item("same");
            run.data(first, second);
            run.main.adapter.headers = 2;
            vv5.s0 cached = run.cachedRow(first, 0);
            View row = cached.itemView;
            run.apply(true);
            check(row.getTag(TAG) == null, "feature discovery only checks mounted rows");
            run.mount(run.list, row); // No bind hook: native may reuse this still-bound cached holder.
            check(row.getTag(TAG) != null && run.edges(cached) == 1, "cached first mount gets the correct card without another bind");
            Object state = row.getTag(TAG);
            Drawable border = (Drawable) field(state, "border");
            int overlayAdds = row.getOverlay().adds;
            for (int mode : new int[]{0x10, 0x20}) {
                row.getResources().getConfiguration().uiMode = mode;
                for (int round = 0; round < 8; round++) {
                    ui(() -> run.list.removeView(row));
                    cached.position = -1;
                    run.mount(run.list, row);
                    check(row.getTag(TAG) == state && row.getOverlay().drawables.contains(border)
                                    && run.edges(cached) == 3,
                            "remount with NO_POSITION retains a complete card in either theme");
                    check(draw(border).rounds == (mode == 0x20 ? 3 : 1), "remounted edge is present on its first draw");
                    cached.position = run.main.adapter.headers;
                    ui(() -> ((View.OnLayoutChangeListener) state).onLayoutChange(row, 0, 1, 400, 161, 0, 0, 400, 160));
                    check(run.edges(cached) == 1 && row.getOverlay().adds == overlayAdds,
                            "stable layout rejoins the author group without reinstalling the border");
                    ViewTreeObserver observer = run.list.getViewTreeObserver();
                    check(observer.pre.size() == 1, "pending mounts share one real-frame recheck");
                    ViewTreeObserver.OnPreDrawListener retry = observer.pre.iterator().next();
                    ui(() -> retry.onPreDraw());
                    check(observer.pre.isEmpty(), "one-shot recheck leaves no ongoing observer");
                }
            }
            ImproveRecyclerView other = new ImproveRecyclerView(run.activity);
            other.adapter = run.main.adapter;
            View unrelated = new View(run.activity);
            vv5.s0 unrelatedHolder = new vv5.s0(unrelated);
            unrelatedHolder.i = first;
            other.holders.put(unrelated, unrelatedHolder);
            run.mount(other, unrelated);
            check(other.getTag(LIST_TAG) == null && unrelated.getTag(TAG) == null,
                    "child hook never discovers or decorates an unowned list");
            run.healthy();
        }
    }
    private static void boundariesAndRecycle() throws Throwable {
        try (Run run = new Run()) {
            vv5.c unknown = new vv5.c() {};
            lk4.b empty = run.item(""), missing = run.item(null), a = run.item("a"), a2 = run.item("a");
            run.data(a, unknown, a2, empty, missing);
            vv5.s0 row = run.row(a, 0);
            ViewOutlineProvider originalOutline = row.itemView.getOutlineProvider();
            boolean originalClip = row.itemView.getClipToOutline();
            row.itemView.getResources().getConfiguration().uiMode = 0x20;
            run.apply(true);
            check(run.edges(row) == 3, "unknown rows break runs");
            run.bind(row, 3, empty); check(run.edges(row) == 3, "empty author never merges");
            run.bind(row, 4, missing); check(run.edges(row) == 3, "null author never merges");
            var old = row.itemView.getTag(TAG);
            row.position = -1; // Native WxRecyclerAdapter does not call the converter l in this case.
            run.invoke(run.recycle, run.main.adapter, new Object[]{row}, () -> null);
            check(row.itemView.getTag(TAG) == null && row.itemView.getOverlay().drawables.isEmpty()
                            && row.itemView.getOutlineProvider() == originalOutline
                            && row.itemView.getClipToOutline() == originalClip,
                    "recycle restores the row even when its position is invalid");
            run.bind(row, 2, a2); check(row.itemView.getTag(TAG) != old, "new item generation on recycled row");
            Object recovered = row.itemView.getTag(TAG), border = field(recovered, "border");
            run.bind(row, 8, a);
            check(row.itemView.getTag(TAG) == recovered && row.itemView.getOverlay().drawables.contains(border)
                            && row.itemView.getOutlineProvider() == recovered && row.itemView.getClipToOutline()
                            && run.edges(row) == 3,
                    "out-of-range bind keeps a complete card without assigning stale neighbours");
            check(draw((Drawable) field(recovered, "shadow")).rounds == 6,
                    "the outer shadow stays present during a pending position");
            run.bind(row, 0, a);
            check(row.itemView.getTag(TAG) == recovered && row.itemView.getOverlay().drawables.contains(border),
                    "stable bind reuses the same decoration");
            RuntimeException original = new IllegalStateException("fixture native failure");
            try { run.invoke(run.bind, run.converter, new Object[]{row, a, 0, 1, false, null}, () -> { throw original; }); throw new AssertionError(); }
            catch (RuntimeException expected) { check(expected == original, "native exception identity"); }
            ViewOutlineProvider foreign = new ViewOutlineProvider() { public void getOutline(View v, Outline o) {} };
            row.itemView.setOutlineProvider(foreign); run.apply(false);
            check(row.itemView.getOutlineProvider() == foreign, "foreign late outline preserved");
            check(run.errors.isEmpty(), "boundaries preserve native behavior");
        }
    }
    private static void cleanupDebtAndCapacity() throws Throwable {
        try (Run run = new Run()) {
            lk4.b a = run.item("a"); run.data(a); vv5.s0 row = run.row(a, 0); run.apply(true);
            run.list.getOverlay().failRemove = true; run.values.put(SnsCardSettings.ENABLED.id(), false);
            run.registry.apply(run.values, 3180L); Handler.drain();
            check(budget(run.services, RuntimeServices.class, "cacheBytes") == SnsCardSettings.STATE_BYTES, "failed cleanup retains reservation");
            var shadow = (android.graphics.drawable.Drawable) field(row.itemView.getTag(TAG), "shadow");
            var canvas = new android.graphics.Canvas(); shadow.draw(canvas); check(canvas.rounds == 0, "failed removal never draws old generation");
            run.list.getOverlay().failRemove = false; run.flush();
            check(row.itemView.getTag(TAG) == null && budget(run.services, RuntimeServices.class, "cacheBytes") == 0, "cleanup retry releases debt");
        }
        try (Run run = new Run()) {
            lk4.b a = run.item("a"); run.data(a); run.apply(true);
            List<vv5.s0> retained = new ArrayList<>();
            for (int i = 0; i < SnsCardSettings.MAX_ROWS; i++) {
                vv5.s0 row = run.row(a, 0); retained.add(row); run.bind(row, 0, a);
            }
            check(retained.get(127).itemView.getTag(TAG) != null && run.context.isActive(), "128th row admitted");
            vv5.s0 rejected = run.row(a, 0); run.bind(rejected, 0, a);
            check(!run.context.isActive(), "129th row aborts affected feature");
            run.flush(); run.values.put(SnsCardSettings.ENABLED.id(), false); run.flush();
            check(rejected.itemView.getTag(TAG) == null, "rejected row never mutated");
            check(budget(run.services, RuntimeServices.class, "cacheBytes") == 0, "capacity rollback releases all");
        }
    }
    private static void sharedObserversAndHomepage() throws Throwable {
        try (Run run = new Run()) {
            run.register(SnsAntiRecallSettings.ID, c -> c.after(run.committed, call -> run.observer++));
            run.register(HomeCapsuleSettings.ID, c -> HomeCapsuleFeature.install(c, run.app));
            lk4.b a = run.item("a"); run.data(a); vv5.s0 row = run.row(a, 0);
            for (int round = 0; round < 20; round++) {
                boolean otherFirst = round % 2 == 0;
                run.values.put(SnsAntiRecallSettings.ENABLED.id(), otherFirst); run.flush();
                run.apply(true); run.values.put(SnsAntiRecallSettings.ENABLED.id(), true); run.flush();
                run.values.put(HomeCapsuleSettings.ENABLED.id(), true); run.values.put(HomeCapsuleSettings.STYLE.id(), 1); run.flush();
                int previous = run.observer; run.commit(); check(run.observer == previous + 1, "one shared observer per native commit");
                check(row.itemView.getTag(TAG) != null, "home enabled cannot disable Moments");
                if (otherFirst) {
                    run.apply(false); previous = run.observer; run.commit(); check(run.observer == previous + 1, "card off keeps anti-recall observer");
                    run.values.put(SnsAntiRecallSettings.ENABLED.id(), false); run.flush();
                } else {
                    run.values.put(SnsAntiRecallSettings.ENABLED.id(), false); run.flush();
                    run.commit(); check(row.itemView.getTag(TAG) != null, "other owner off keeps card"); run.apply(false);
                }
                run.values.put(HomeCapsuleSettings.ENABLED.id(), false); run.flush();
            }
            check(run.errors.isEmpty(), "bidirectional hooks/owners remain isolated");
        }
    }
    public static void main(String[] args) throws Throwable {
        groupingAndReuse(); darkAppearanceTracksConfiguration(); transientIdentityRecoversBeforeDraw(); cachedChildrenKeepCards(); boundariesAndRecycle(); cleanupDebtAndCapacity(); sharedObserversAndHomepage();
        System.out.println("PASS Moments card " + assertions + " assertions: grouping, memory list/header offset, cached mount/no-position reuse, true recycling, hot-enable, dark full ring and light mode, geometry, 24 toggles, shared observer/home 20 rounds, failure/debt/capacity. No ART/pixel claim.");
    }
}
