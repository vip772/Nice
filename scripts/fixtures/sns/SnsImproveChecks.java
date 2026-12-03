package com.nice.mm.runtime;

import static com.nice.mm.runtime.SnsTestSupport.*;
import com.nice.mm.core.feature.SnsAntiRecallSettings;
import com.nice.mm.core.feature.SnsWire;
import com.tencent.mm.plugin.sns.storage.SnsInfo;
import com.tencent.mm.plugin.sns.storage.f2;
import java.util.Arrays;

/** Native Improve getter and detached rows; actual API102 ownership/installer/worker remain real. */
public final class SnsImproveChecks {
    private static final String CUSTOM = "[动态已撤回]";

    private static f2 store() {
        var store = new f2();
        store.detachedReads = true;
        com.tencent.mm.plugin.sns.model.p4.store = store;
        com.tencent.mm.modelbase.r1.sent.clear();
        b41.y1.current = "fixture-account";
        lk4.g.posted = 0;
        lk4.g.fail = false;
        jp0.i.override = null;
        return store;
    }

    private static jk4.p cache(f2 store, long id) throws Exception {
        SnsInfo row = row(id, snapshot(id, 0).toByteArray());
        row.field_content = SnsPostChecks.timeline("visible Improve post");
        store.rows.put(id, row);
        store.d.contents.put(id, row.field_content.clone());
        var model = new jk4.p();
        model.field_snsId = id;
        model.field_content = row.field_content.clone();
        store.visible.put(id, model);
        return model;
    }

    private static void view(jk4.p model) throws Throwable {
        call(jk4.p.class.getMethod("i1"), model, new Object[0], args -> model.i1());
    }

    private static String shown(f2 store, long id) {
        return SnsWire.parse(store.visible.get(id).i1().toByteArray()).text(5);
    }

    private static void pageRead() throws Throwable {
        var store = store();
        try (var h = new Harness()) {
            h.config.put(SnsAntiRecallSettings.CUSTOM_MARK_ENABLED.id(), true);
            h.config.put(SnsAntiRecallSettings.CUSTOM_MARK_TEXT.id(), CUSTOM);
            h.apply(true, false);
            var model = cache(store, 900);
            // 3180 jk4.m directly decodes im.t6.q0; there is deliberately no SnsInfo.getTimeLine.
            view(model);
            SnsRefreshChecks.refresh(true, 0, 0);
            var request = SnsRefreshChecks.pending(900);
            SnsRefreshChecks.response(request, 0, 0, 900, 1, 0);
            await(() -> store.writes.get() == 1, "Improve detail never persisted configured hint");
            await(() -> lk4.g.posted == 1, "Improve write emitted no MVVM UPDATE event");
            android.os.Handler.drain();
            check(shown(store, 900).equals(CUSTOM + " visible Improve post"),
                    "Improve visible model/lazy timeline stayed stale after deletion");
            check(h.errors.isEmpty(), "Improve errors " + h.errors);
        }
    }

    private static void detachedNotification() throws Throwable {
        var store = store();
        try (var h = new Harness()) {
            h.apply(true, false);
            var model = cache(store, 901);
            model.i1(); // Prime the independent native lazy value without a legacy reader.
            check(store.L1(901) != store.L1(901), "fixture must return distinct native row instances");
            call(signal("R"), new com.tencent.mm.plugin.sns.model.f3(), signalArgs(11, 0, 901), args -> true);
            await(() -> store.writes.get() == 1, "confirmed signal did not persist hint");
            await(() -> lk4.g.posted == 1, "detached write lacks native Improve update publication");
            android.os.Handler.drain();
            check(shown(store, 901).equals(MARK + " visible Improve post"),
                    "database hint did not reach independent visible Improve model");
            check(Arrays.equals(store.rows.get(901L).field_content, SnsPostChecks.timeline("visible Improve post")),
                    "fixture accidentally shared database worker row with page seed");
            check(h.errors.isEmpty(), "detached errors " + h.errors);
        }
    }

    private static void unavailablePage() throws Throwable {
        var store = store();
        try (var h = new Harness()) {
            h.config.put(SnsAntiRecallSettings.CUSTOM_MARK_ENABLED.id(), true);
            h.config.put(SnsAntiRecallSettings.CUSTOM_MARK_TEXT.id(), CUSTOM);
            h.apply(true, false);
            var model = cache(store, 902);
            view(model);
            view(model);
            var ad = cache(store, 903); ad.ad = true; view(ad);
            var invalid = cache(store, 904); invalid.field_type = 0; view(invalid);
            SnsRefreshChecks.refresh(true, 0, 0);
            check(com.tencent.mm.modelbase.r1.sent.size() == 1, "duplicate/ad/invalid Improve observation queued detail");
            SnsRefreshChecks.response(SnsRefreshChecks.pending(902), 4, -1, 0, 0, 1);
            await(() -> lk4.g.posted == 1, "unavailable Improve page not notified");
            android.os.Handler.drain();
            check(shown(store, 902).equals(SnsRefreshChecks.UNAVAILABLE + " " + CUSTOM + " visible Improve post"),
                    "server refusal lost custom hint on Improve page");
            android.os.SystemClock.offset += 61_000;
            SnsRefreshChecks.refresh(true, 0, 0);
            SnsRefreshChecks.response(SnsRefreshChecks.pending(902), 0, 0, 902, 0, 0);
            await(() -> store.writes.get() == 2, "availability restore did not persist its content CAS");
            // Refresh may also republish the existing unavailable hint before the detail
            // reply. Wait for the restored visible body, not an assumed event count of two.
            await(() -> {
                android.os.Handler.drain();
                return shown(store, 902).equals("visible Improve post");
            }, "availability restored but Improve page stayed marked");
            check(store.d.attempts.get() == 2, "availability restore performed an extra CAS");
            check(h.errors.isEmpty(), "Improve unavailable errors " + h.errors);
        }
    }
    private static void publicationBoundaries() throws Throwable {
        for (int mode = 0; mode < 6; mode++) {
            var store = store();
            try (var h = new Harness()) {
                h.apply(true, false);
                var model = cache(store, 910); model.i1();
                final int scenario = mode;
                store.d.afterWrite = () -> {
                    if (scenario == 0) b41.y1.current = "other-account";
                    if (scenario == 1) {
                        var foreign = new lk4.h(); foreign.g = new f2().d; jp0.i.override = foreign;
                    }
                    if (scenario == 2) h.apply(false, false);
                    if (scenario == 3) lk4.g.fail = true;
                    if (scenario == 4) store.failLegacy = true;
                    if (scenario == 5) store.d.contents.put(910L, SnsPostChecks.timeline("newer native content"));
                };
                call(signal("R"), new com.tencent.mm.plugin.sns.model.f3(), signalArgs(11, 0, 910), args -> true);
                await(() -> store.writes.get() == 1, "boundary CAS did not complete mode " + mode);
                if (mode < 3) {
                    // Closing waits for the owned worker; a late callback must not publish into the next owner.
                    h.close();
                    android.os.Handler.drain();
                    check(lk4.g.posted == 0, "account/database/close boundary published mode " + mode);
                } else if (mode == 3) {
                    await(() -> !h.errors.isEmpty(), "native event failure not reported");
                    check(lk4.g.posted == 0, "failed event reported success");
                    lk4.g.fail = false;
                    store.d.afterWrite = null;
                    cache(store, 911);
                    call(signal("R"), new com.tencent.mm.plugin.sns.model.f3(), signalArgs(11, 0, 911), args -> true);
                    await(() -> lk4.g.posted == 1, "event failure killed worker");
                } else {
                    await(() -> lk4.g.posted == 1, "legacy failure/current-data race suppressed native event");
                    android.os.Handler.drain();
                    String expected = mode == 5 ? "newer native content" : MARK + " visible Improve post";
                    check(shown(store, 910).equals(expected), "event did not reread current DB mode " + mode);
                    check(mode == 4 ? !h.errors.isEmpty() : h.errors.isEmpty(), "boundary error isolation mode " + mode);
                }
            } finally {
                b41.y1.current = "fixture-account"; jp0.i.override = null; lk4.g.fail = false;
            }
        }
    }
    private static void lostCas() throws Throwable {
        var store = store();
        try (var h = new Harness()) {
            h.apply(true, false); cache(store, 920).i1();
            byte[] fresh = SnsPostChecks.timeline("native won CAS");
            store.d.beforeCompare = () -> store.d.contents.put(920L, fresh);
            call(signal("R"), new com.tencent.mm.plugin.sns.model.f3(), signalArgs(11, 0, 920), args -> true);
            await(() -> store.d.completed.get() == 1, "lost CAS incomplete");
            h.close();
            check(store.writes.get() == 0 && lk4.g.posted == 0 && Arrays.equals(store.d.contents.get(920L), fresh),
                    "lost CAS published stale Improve update");
        }
    }
    public static void main(String[] args) throws Throwable {
        if (args.length == 0 || args[0].equals("read")) pageRead();
        if (args.length == 0 || args[0].equals("notify")) detachedNotification();
        if (args.length == 0) {
            unavailablePage();
            publicationBoundaries();
            lostCas();
            for (int cycle = 0; cycle < 20; cycle++) pageRead();
        }
        check(RuntimeHookChecks.hooks.isEmpty(), "Improve owner leaked hooks");
        System.out.println("PASS Improve native-reader-only/detail/CAS/MVVM independent page; refusal/restore/ad/dedup, event/legacy failures, close/account/database/CAS races and 20 reopen cycles");
    }
}