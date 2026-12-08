package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.features.sns.SnsAntiRecallFeature;
import com.tencent.mm.plugin.sns.ui.improve.component.*;
import com.tencent.mm.plugin.sns.ui.improve.view.ImproveRecyclerView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/** Real installers and resource owners; Android/native method bodies remain explicit doubles. */
public final class SnsCardIntegrationChecks {
    private static final int TAG = 0x7e0f4e65;
    private static int assertions;
    private static void check(boolean value, String label) {
        assertions++;
        if (!value) throw new AssertionError(label);
    }
    private static Object field(Object value, String name) throws Exception {
        Field member = value.getClass().getDeclaredField(name);
        member.setAccessible(true);
        return member.get(value);
    }
    private static void enabled(SnsCardChecks.Run run, String id) {
        check("ENABLED".equals(run.registry.states().get(id)), id + " remains enabled: " + run.registry.states());
    }
    private static void realRecall() throws Throwable {
        try (var run = new SnsCardChecks.Run()) {
            gp0.j1.initialized = true;
            b41.y1.current = "fixture-account";
            com.tencent.mm.plugin.sns.model.p4.store = new com.tencent.mm.plugin.sns.storage.f2();
            run.register(SnsAntiRecallSettings.ID, c -> SnsAntiRecallFeature.install(c, run.app));
            lk4.b first = run.item("same"), second = run.item("same");
            run.data(first, second);
            vv5.s0 row = run.row(first, 0);
            Method caption = fk4.m2.class.getDeclaredMethod("p", lk4.b.class);
            for (int round = 0; round < 20; round++) {
                boolean recallFirst = round % 2 == 0;
                if (recallFirst) { run.values.put(SnsAntiRecallSettings.ENABLED.id(), true); run.flush(); }
                run.apply(true);
                run.values.put(SnsAntiRecallSettings.ENABLED.id(), true);
                run.values.put(SnsAntiRecallSettings.COMMENT_ENABLED.id(), true);
                run.flush();
                enabled(run, SnsCardSettings.ID); enabled(run, SnsAntiRecallSettings.ID);
                check(nativeHooks.containsKey(caption), "real anti-recall caption modifier installed");
                var retainedCommit = nativeHooks.get(run.committed);
                run.commit();
                check(run.edges(row) == 1, "real shared reload keeps joined card");
                if (recallFirst) {
                    run.apply(false);
                    check(nativeHooks.get(run.committed) == retainedCommit, "card close leaves shared physical observer");
                    check(nativeHooks.containsKey(caption), "card close leaves caption modifier");
                    run.commit();
                } else {
                    run.values.put(SnsAntiRecallSettings.ENABLED.id(), false);
                    run.values.put(SnsAntiRecallSettings.COMMENT_ENABLED.id(), false);
                    run.flush();
                    check(nativeHooks.get(run.committed) == retainedCommit, "recall close leaves card observer");
                    check(!nativeHooks.containsKey(caption), "recall releases only own caption modifier");
                    run.commit(); check(run.edges(row) == 1, "card survives recall close");
                    run.apply(false);
                }
                run.values.put(SnsAntiRecallSettings.ENABLED.id(), false);
                run.values.put(SnsAntiRecallSettings.COMMENT_ENABLED.id(), false);
                run.flush();
                check(nativeHooks.isEmpty(), "both installers close without native residue");
            }
            check(run.errors.isEmpty(), "real recall/card installers are healthy");
        }
    }
    private static void failureRollback() throws Throwable {
        for (int index = 0; index < 5; index++) {
            try (var run = new SnsCardChecks.Run()) {
                Method target = switch (index) {
                    case 0 -> run.bind;
                    case 1 -> run.recycle;
                    case 2 -> run.childAdded;
                    case 3 -> run.committed;
                    default -> android.app.Activity.class.getDeclaredMethod("onResume");
                };
                failTarget = target;
                run.values.put(SnsCardSettings.ENABLED.id(), true);
                run.registry.apply(run.values, 3180L); Handler.drain();
                check(!run.context.isActive() && !run.errors.isEmpty(), "each physical installation failure is visible");
                run.values.put(SnsCardSettings.ENABLED.id(), false);
                failTarget = null; run.flush();
                check(nativeHooks.isEmpty() && budget(run.services, RuntimeServices.class, "cacheBytes") == 0,
                        "partial install releases hooks and weighted state");
                run.errors.clear(); run.apply(true); enabled(run, SnsCardSettings.ID);
            } finally { failTarget = null; }
        }
        try (var run = new SnsCardChecks.Run()) {
            ResourceBudget bytes = (ResourceBudget) PaymentInstallationBudgetChecks.field(run.services, RuntimeServices.class, "cacheBytes");
            AutoCloseable occupied = bytes.reserve(SnsCardSettings.ID, SnsCardSettings.STATE_BYTES);
            try {
                run.values.put(SnsCardSettings.ENABLED.id(), true);
                run.registry.apply(run.values, 3180L); Handler.drain();
                check(!run.context.isActive() && nativeHooks.isEmpty(), "weighted-capacity rejection occurs before installation");
                check(bytes.used() == SnsCardSettings.STATE_BYTES, "rejection does not steal existing reservation");
                run.values.put(SnsCardSettings.ENABLED.id(), false); run.flush();
            } finally { occupied.close(); }
            run.errors.clear(); run.apply(true); enabled(run, SnsCardSettings.ID);
        }
        try (var run = new SnsCardChecks.Run()) {
            run.apply(true); failUnhookTarget = run.bind;
            run.values.put(SnsCardSettings.ENABLED.id(), false);
            run.registry.apply(run.values, 3180L); Handler.drain();
            check(nativeHooks.containsKey(run.bind), "failed unhook retains physical ownership");
            check(budget(run.services, RuntimeServices.class, "handles") > 0, "failed unhook remains charged");
            failUnhookTarget = null; run.flush();
            check(nativeHooks.isEmpty() && budget(run.services, RuntimeServices.class, "handles") == 0,
                    "unhook retry releases ownership");
        } finally { failUnhookTarget = null; }
    }
    private static void callbacks() throws Throwable {
        try (var run = new SnsCardChecks.Run()) {
            var item = run.item("a"); run.data(item); var row = run.row(item, 0);
            run.apply(true);
            var owner = field(row.itemView.getTag(TAG), "owner");
            Object runtime = ((java.lang.ref.WeakReference<?>) owner).get();
            var lane = (com.nice.mm.core.lifecycle.KeyedCallbacks) field(runtime, "updates");
            Method schedule = runtime.getClass().getDeclaredMethod("scheduleReplay", boolean.class); schedule.setAccessible(true);
            for (int i = 0; i < 200; i++) schedule.invoke(runtime, false);
            check(lane.outstandingCount() == 1, "repeated commits stay in one callback slot");
            List<Runnable> late = Handler.snapshot();
            run.apply(false); run.apply(true);
            Object replacement = row.itemView.getTag(TAG);
            for (Runnable action : late) Looper.onMain(action);
            check(row.itemView.getTag(TAG) == replacement, "cancelled old callbacks cannot modify new generation");
            run.healthy();
        }
        try (var run = new SnsCardChecks.Run()) {
            Handler.rejecting = true;
            run.values.put(SnsCardSettings.ENABLED.id(), true);
            run.registry.apply(run.values, 3180L);
            check(!run.context.isActive() && !run.errors.isEmpty(), "update dispatch rejection aborts only owner");
            Handler.rejecting = false;
            run.values.put(SnsCardSettings.ENABLED.id(), false); run.flush();
            check(nativeHooks.isEmpty() && budget(run.services, RuntimeServices.class, "cacheBytes") == 0,
                    "dispatch rejection rollback returns capacity");
        } finally { Handler.rejecting = false; }
        try (var run = new SnsCardChecks.Run()) {
            var item = run.item("a"); run.data(item); var row = run.row(item, 0); run.apply(true);
            Handler.rejecting = true;
            run.values.put(SnsCardSettings.ENABLED.id(), false); run.registry.apply(run.values, 3180L);
            check(budget(run.services, RuntimeServices.class, "cacheBytes") == SnsCardSettings.STATE_BYTES,
                    "refused cleanup is not falsely released");
            run.values.put(SnsCardSettings.ENABLED.id(), true); run.registry.apply(run.values, 3180L);
            check(!run.context.isActive(), "pending cleanup prevents another generation");
            Handler.rejecting = false;
            run.values.put(SnsCardSettings.ENABLED.id(), false); run.flush();
            check(row.itemView.getTag(TAG) == null && budget(run.services, RuntimeServices.class, "cacheBytes") == 0,
                    "cleanup resumes on a control event");
        } finally { Handler.rejecting = false; }
    }
    private static void lists() throws Throwable {
        try (var run = new SnsCardChecks.Run()) {
            var item = run.item("a"); run.data(item); run.row(item, 0); run.apply(true);
            for (int index = 2; index <= 3; index++) {
                ImproveMainUIC main = new ImproveMainUIC(); main.adapter.items(List.of(item));
                var list = new ImproveRecyclerView(run.activity); list.adapter = main.adapter; list.layout(0, 0, 400, 800);
                ((ViewGroup) run.activity.getWindow().getDecorView()).addView(list);
                var row = new View(run.activity); row.layout(0, 0, 400, 160);
                var holder = new vv5.s0(row); holder.i = item; holder.m = list; holder.position = 0;
                list.holders.put(row, holder); list.addView(row);
                run.invoke(run.bind, new y0(main), new Object[]{holder, item, 0, 1, false, null}, () -> null);
                if (index == 2) check(run.context.isActive() && row.getTag(TAG) != null, "second list admitted");
                else check(!run.context.isActive() && row.getTag(TAG) == null, "third list rejected before mutation");
            }
            run.values.put(SnsCardSettings.ENABLED.id(), false); run.flush();
            check(budget(run.services, RuntimeServices.class, "cacheBytes") == 0, "multi-list failure rolls back all owned state");
        }
    }
    public static void main(String[] args) throws Throwable {
        realRecall(); failureRollback(); callbacks(); lists();
        System.out.println("PASS Moments integration " + assertions + " assertions: real anti-recall installer 20 cycles/both orders, five install failures, weighted refusal, unhook/dispatch/cleanup debt, coalescing, late callbacks, two/three lists. Native/Android doubles; no device claim.");
    }
    private SnsCardIntegrationChecks() { }
}
