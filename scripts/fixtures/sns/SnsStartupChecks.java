package com.nice.mm.runtime;

import static com.nice.mm.runtime.SnsTestSupport.*;

import android.app.Application;
import android.os.Handler;
import com.nice.mm.core.feature.SnsAntiRecallSettings;
import com.nice.mm.core.feature.SnsWire;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import com.tencent.mm.plugin.sns.model.p4;
import com.tencent.mm.plugin.sns.storage.f2;

/** Real installer, registry and startup retry; Android and native account/storage are doubles. */
public final class SnsStartupChecks {
    private static final String CUSTOM = "[动态已删除]";

    private static void reset() {
        gp0.j1.initialized = true;
        p4.beforeGet = null;
        p4.failure = null;
        p4.reads = 0;
        p4.store = new f2();
        b41.y1.current = "fixture-account";
        jp0.i.override = null;
        lk4.g.posted = 0;
        lk4.g.fail = false;
    }

    private static void enable(Harness h, boolean comments) {
        h.config.put(SnsAntiRecallSettings.ENABLED.id(), true);
        h.config.put(SnsAntiRecallSettings.COMMENT_ENABLED.id(), comments);
        h.config.put(SnsAntiRecallSettings.CUSTOM_MARK_ENABLED.id(), true);
        h.config.put(SnsAntiRecallSettings.CUSTOM_MARK_TEXT.id(), CUSTOM);
        h.registry.apply(h.config, 3180);
    }

    private static void waiting(Harness h, String reason) {
        check("WAITING".equals(h.registry.states().get(SnsAntiRecallSettings.ID)),
                reason + ": expected recoverable WAITING, got " + h.registry.states() + " errors=" + h.errors);
        check(h.registry.waitingForHost() && h.registry.needsRecovery(), "startup retry gate missing");
        check(RuntimeHookChecks.hooks.isEmpty(), "waiting installation leaked partial hooks");
        check(h.errors.isEmpty(), "native account-not-ready was reported as a real feature error");
    }

    private static void labelAfterRecovery(Harness h, long id) throws Throwable {
        f2 store = p4.store;
        store.detachedReads = true;
        var seed = row(id, snapshot(id, 0).toByteArray());
        seed.field_content = SnsPostChecks.timeline("retained post");
        store.rows.put(id, seed);
        store.d.contents.put(id, seed.field_content.clone());
        var page = new jk4.p();
        page.field_snsId = id;
        page.field_content = seed.field_content.clone();
        page.i1();
        store.visible.put(id, page);
        call(signal("R"), new com.tencent.mm.plugin.sns.model.f3(), signalArgs(11, 0, id), args -> true);
        await(() -> lk4.g.posted == 1, "recovered feature never published configured moment hint");
        Handler.drain();
        check(SnsWire.parse(store.d.contents.get(id)).text(5).equals(CUSTOM + " retained post"),
                "recovered feature lost custom text in database");
        check(SnsWire.parse(store.visible.get(id).i1().toByteArray()).text(5).equals(CUSTOM + " retained post"),
                "recovered feature did not refresh independent Improve page");
        check(h.errors.isEmpty(), "recovery errors " + h.errors);
    }

    private static void coldStart(boolean comments) throws Throwable {
        reset();
        gp0.j1.initialized = false;
        var app = new Application();
        try (var h = new Harness()) {
            enable(h, comments);
            waiting(h, "cold account");
            check(p4.reads == 0, "cold install called initializing SNS storage instead of waiting");
            HostRecoverySignals[] owner = new HostRecoverySignals[1];
            owner[0] = HostRecoverySignals.open(app, h.registry::needsRecovery, h.registry::waitingForHost, () -> {
                h.registry.apply(h.config, 3180);
                owner[0].dependenciesChanged();
            });
            try {
                owner[0].dependenciesChanged();
                check(Handler.pending() == 1, "cold start did not schedule one bounded retry");
                // Account becomes ready with no Activity resume or configuration notification.
                gp0.j1.initialized = true;
                Handler.expire();
                check("ENABLED".equals(h.registry.states().get(SnsAntiRecallSettings.ID)), "timer did not recover SNS");
                check(!h.registry.waitingForHost() && !h.registry.needsRecovery(), "successful recovery kept retry gate");
                check(RuntimeHookChecks.hooks.containsKey(setter()) == comments, "comment switch changed during recovery");
                labelAfterRecovery(h, 1001);
                check(Handler.pending() == 0, "healthy SNS retained a retry or request timer");
            } finally {
                owner[0].close();
            }
        } finally {
            reset();
        }
        check(app.callbacks() == 0 && RuntimeHookChecks.hooks.isEmpty(), "recovery owner cleanup");
    }

    private static void accountRace() throws Throwable {
        reset();
        p4.beforeGet = () -> gp0.j1.initialized = false;
        try (var h = new Harness()) {
            enable(h, true);
            waiting(h, "account became unavailable after readiness check");
            check(p4.reads == 1, "account race did not reach real SNS storage boundary");
            gp0.j1.initialized = true;
            h.registry.apply(h.config, 3180);
            check("ENABLED".equals(h.registry.states().get(SnsAntiRecallSettings.ID)), "race did not recover");
            labelAfterRecovery(h, 1002);
        } finally {
            reset();
        }
    }

    private static void failuresAndComments() throws Throwable {
        reset();
        gp0.j1.initialized = false;
        try (var h = new Harness()) {
            h.apply(false, true);
            check(p4.reads == 0, "comments-only installation acquired moment storage");
            var retained = row(42, snapshot(42, 1, node(7, "comment")).toByteArray());
            var deleted = node(7, "comment");
            deleted.s = 1;
            set(retained, snapshot(42, 1, deleted).toByteArray());
            check(decode(retained.field_attrBuf).CommentUserList.getFirst().h.equals(MARK + " comment"),
                    "comments-only marking changed while moment account unavailable");
        } finally {
            reset();
        }
        var failure = new IllegalStateException("unrelated native storage error");
        p4.failure = failure;
        try (var h = new Harness()) {
            enable(h, true);
            check("FAILED".equals(h.registry.states().get(SnsAntiRecallSettings.ID)), "real error became WAITING");
            check(!h.registry.waitingForHost() && h.errors.contains(failure), "real error identity was lost");
            check(RuntimeHookChecks.hooks.isEmpty(), "real error did not roll back installed comment hooks");
        } finally {
            reset();
        }
        try (var h = new Harness()) {
            gp0.j1.initialized = false;
            enable(h, false);
            waiting(h, "disable while waiting");
            h.apply(false, true);
            gp0.j1.initialized = true;
            h.registry.apply(h.config, 3180);
            check(!RuntimeHookChecks.hooks.containsKey(signal("R")) && RuntimeHookChecks.hooks.containsKey(setter()),
                    "late readiness reopened disabled moment feature");
            check(h.errors.isEmpty(), "disable/reconfigure errors " + h.errors);
        } finally {
            reset();
        }
    }

    public static void main(String[] args) throws Throwable {
        if (args.length > 0 && args[0].equals("race")) {
            accountRace();
        } else {
            for (int cycle = 0; cycle < 20; cycle++) coldStart((cycle & 1) != 0);
            accountRace();
            failuresAndComments();
        }
        check(RuntimeHookChecks.hooks.isEmpty() && Handler.pending() == 0, "startup checks leaked resources");
        System.out.println("PASS SNS native account-not-ready, 20 cold starts/timer-only recoveries, custom moment hint through CAS/MVVM, readiness race, exact real-error identity, comments-only and disabled-owner isolation");
    }
}
