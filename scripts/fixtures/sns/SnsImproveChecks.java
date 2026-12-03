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

    private static java.lang.reflect.Method changeCheck() throws Exception {
        return fk4.m2.class.getMethod("p", lk4.b.class);
    }
    private static boolean changed(fk4.m2 measure, lk4.b item) throws Throwable {
        return (Boolean) call(changeCheck(), measure, new Object[]{item}, args -> measure.p((lk4.b) args[0]));
    }
    private static fk4.m2 captionHolder() {
        var measure = new fk4.m2();
        // The real API102 production hook is dispatched before h replaces p0.
        measure.fixtureChangeCheck = item -> changed(measure, item);
        return measure;
    }
    private static void view(jk4.p model) throws Throwable {
        changed(new fk4.m2(), new lk4.b(model, false));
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
    private static java.lang.reflect.Method adapterCommit() throws Exception {
        return com.tencent.mm.plugin.sns.ui.improve.component.h2.class.getMethod("q", zs3.s1.class);
    }
    private static com.tencent.mm.plugin.mvvmlist.MvvmList gatedList(f2 store, at3.f source) throws Exception {
        var list = new com.tencent.mm.plugin.mvvmlist.MvvmList(source, store);
        var callback = adapterCommit();
        list.fixtureCallback = event -> call(callback, list.r, new Object[]{event}, args -> {
            list.r.q((zs3.s1) args[0]);
            return null;
        });
        store.fixtureList = list;
        return list;
    }
    private static jk4.p reloadSeed(f2 store, com.tencent.mm.plugin.mvvmlist.MvvmList list,
                                   long id, long rowid) throws Throwable {
        var model = cache(store, id);
        check(id != rowid, "reload input must distinguish SNS ID from the list's stable rowid");
        store.fixtureRowids.put(id, rowid);
        model.systemRowid = rowid;
        model.field_attrBuf = store.rows.get(id).field_attrBuf.clone();
        view(model);
        model.Z0().getTimeLine();
        list.fixtureSeed(model);
        return model;
    }
    private static void commit(com.tencent.mm.plugin.mvvmlist.MvvmList list, zs3.s1 event) throws Throwable {
        var method = list.getClass().getMethod("C", zs3.s1.class);
        call(method, list, new Object[]{event}, args -> {
            list.C((zs3.s1) args[0]);
            return null;
        });
    }
    private static String classicShown(f2 store, long id) {
        return SnsWire.parse(store.visible.get(id).Z0().getTimeLine().toByteArray()).text(5);
    }
    private static void drain(com.tencent.mm.plugin.mvvmlist.MvvmList list) {
        android.os.Handler.drain();
        list.fixtureDrainUpdates();
    }
    private static void idle(Harness h) throws Exception {
        var tasks = RuntimeServices.class.getDeclaredField("tasks"); tasks.setAccessible(true);
        Object pool = tasks.get(h.services);
        var owners = pool.getClass().getDeclaredField("owners"); owners.setAccessible(true);
        com.nice.mm.core.lifecycle.TaskOwner owner;
        synchronized (pool) {
            owner = ((java.util.Map<String, com.nice.mm.core.lifecycle.TaskOwner>) owners.get(pool))
                    .get(SnsAntiRecallSettings.ID);
        }
        if (owner != null) await(() -> owner.size() == 0, "reload publication worker did not finish");
    }
    private static void markWhileReloading(f2 store, com.tencent.mm.plugin.mvvmlist.MvvmList list,
                                          long id) throws Throwable {
        call(signal("R"), new com.tencent.mm.plugin.sns.model.f3(), signalArgs(11, 0, id), args -> true);
        await(() -> store.writes.get() == 1 && lk4.g.posted == 1,
                "reload setup did not complete its real confirmed-deletion CAS and publication");
        drain(list);
        check(list.fixtureMissingDrops == 1 && list.fixtureApplied == 0,
                "UPDATE must be rejected by the native non-inserting path while staging is empty");
        check(SnsWire.parse(store.d.contents.get(id)).text(5).equals(CUSTOM + " visible Improve post"),
                "reload setup did not persist the configured caption");
        check(classicShown(store, id).equals("visible Improve post"),
                "a rejected UPDATE changed the independent classic row before reload commit");
    }
    private static void reloadCommit() throws Throwable {
        for (zs3.l0 type : new zs3.l0[]{zs3.l0.h, zs3.l0.m}) {
            var store = store();
            try (var h = new Harness()) {
                h.config.put(SnsAntiRecallSettings.CUSTOM_MARK_ENABLED.id(), true);
                h.config.put(SnsAntiRecallSettings.CUSTOM_MARK_TEXT.id(), CUSTOM);
                h.config.put(SnsAntiRecallSettings.COMMENT_CUSTOM_MARK_ENABLED.id(), true);
                h.config.put(SnsAntiRecallSettings.COMMENT_CUSTOM_MARK_TEXT.id(), "[评论已撤回]");
                h.apply(true, true);
                var source = new lk4.e();
                var list = gatedList(store, source);
                long id = type == zs3.l0.h ? 930 : 931;
                long rowid = type == zs3.l0.h ? 41 : 42;
                var original = reloadSeed(store, list, id, rowid);
                var row = store.rows.get(id);
                row.field_attrBuf = snapshot(id, 1, node(7, "cached comment")).toByteArray();
                // The existing comment transform completes in native w5.o before T7 snapshots
                // the row. The later post worker changes only content, after that DB read.
                SnsReplacementChecks.replace(row, snapshot(id, 0));
                check(decode(row.field_attrBuf).CommentUserList.get(0).h.equals("[评论已撤回] cached comment"),
                        "comment control did not run the production replacement transform");
                var snapshot = source.fixtureSnapshot(store);
                check(snapshot.get(0).systemRowid == rowid && snapshot.get(0).field_snsId == id,
                        "DB snapshot lost native rowid identity");
                var event = list.fixtureReload(snapshot, type);
                markWhileReloading(store, list, id);
                commit(list, event);
                check(decode(store.visible.get(id).Z0().field_attrBuf).CommentUserList.get(0).h
                                .equals("[评论已撤回] cached comment"),
                        "pre-snapshot comment hint did not bind at native reload commit");
                await(() -> {
                    drain(list);
                    return classicShown(store, id).equals(CUSTOM + " visible Improve post");
                }, "successful SNS reload commit did not republish the persisted caption to the classic row");
                idle(h); drain(list);
                check(store.visible.get(id) != original && store.visible.get(id).systemRowid == rowid,
                        "reload replay did not bind a new model at the original stable rowid");
                check(shown(store, id).equals(CUSTOM + " visible Improve post"),
                        "Improve timeline lazy did not receive the same fresh body as the classic lazy");
                check(store.writes.get() == 1 && store.d.attempts.get() == 1 && lk4.g.posted == 2,
                        "reload repair added another CAS or an UPDATE feedback loop");
                check(list.fixtureCommits == 2 && list.r.fixtureCalls == 2 && list.fixtureApplied == 1,
                        "reload/replay did not cross the successful native commit and matched UPDATE once each");
                check(com.tencent.mm.modelbase.r1.sent.isEmpty(), "reload repair added a detail request");
                check(h.errors.isEmpty(), "reload errors " + h.errors);
            }
        }
        check(RuntimeHookChecks.hooks.isEmpty(), "reload commit leaked hooks");
        System.out.println("PASS native-gated RefreshAll/FirstCreate: old DB snapshot, dropped non-inserting UPDATE, successful h2.q commit and fresh rowid-matched classic/Improve bodies; comments already in snapshot, one CAS, no feedback loop");
    }
    private static void reloadBoundaries() throws Throwable {
        for (int mode = 0; mode < 7; mode++) {
            var store = store();
            try (var h = new Harness()) {
                h.config.put(SnsAntiRecallSettings.CUSTOM_MARK_ENABLED.id(), true);
                h.config.put(SnsAntiRecallSettings.CUSTOM_MARK_TEXT.id(), CUSTOM);
                h.apply(true, false);
                var source = new lk4.e();
                var list = gatedList(store, mode == 0 ? new at3.f() { } : source);
                long id = 940 + mode;
                reloadSeed(store, list, id, 51 + mode);
                var snapshot = source.fixtureSnapshot(store);
                var event = list.fixtureReload(snapshot, mode == 1 ? zs3.l0.e : zs3.l0.h);
                markWhileReloading(store, list, id);
                var failure = new IllegalStateException("native reload boundary " + mode);
                if (mode == 2) list.q = list.z.incrementAndGet();
                if (mode == 3) event = new zs3.s1(snapshot, list.n - 1, java.util.List.of(),
                        java.util.List.of(zs3.l0.h), 0, list.z.get());
                if (mode == 4) list.fixtureFailure = failure;
                if (mode == 5) list.r.fixtureFailure = failure;
                if (mode == 6) {
                    var method = adapterCommit();
                    var saved = RuntimeHookChecks.hooks.get(method);
                    check(saved != null, "reload adapter observation is absent");
                    list.fixtureCallback = pending -> call(saved, method, list.r, new Object[]{pending}, args -> {
                        list.r.q((zs3.s1) args[0]);
                        return null;
                    });
                    h.apply(false, false);
                }
                try {
                    commit(list, event);
                    check(mode != 4 && mode != 5, "native reload exception was swallowed");
                } catch (IllegalStateException actual) {
                    check((mode == 4 || mode == 5) && actual == failure, "native reload exception identity changed");
                }
                idle(h); drain(list);
                check(lk4.g.posted == 1 && store.writes.get() == 1 && store.d.attempts.get() == 1,
                        "foreign/update/stale/failed/closed reload republished or rewrote in mode " + mode);
                check(classicShown(store, id).equals("visible Improve post"),
                        "excluded reload unexpectedly changed the classic post in mode " + mode);
                check(list.r.fixtureCalls == (mode == 2 || mode == 3 || mode == 4 ? 0 : 1),
                        "native C gate incorrectly called or skipped its success callback in mode " + mode);
                check(h.errors.isEmpty(), "reload boundary errors " + mode + ": " + h.errors);
            }
        }
        check(RuntimeHookChecks.hooks.isEmpty(), "reload boundaries leaked hooks");
        System.out.println("PASS reload isolation for foreign data source, ordinary UPDATE, stale load/version, native C/adapter exceptions and closed-generation callback");
    }

    /** Explicit m2/h/s/t and W0/View x/y contracts, independent of installed hooks. */
    private static void captionContracts() throws Throwable {
        var old = new jk4.p(); old.field_snsId = 960; old.systemRowid = 61; old.field_createTime = 1700000000;
        old.field_content = SnsPostChecks.timeline("visible Improve post");
        var measure = new fk4.m2(); var holder = new vv5.s0();
        check(measure.h(holder, new lk4.b(old, false), 0), "first native caption bind must load text");
        var fresh = old.fixtureCopy(); fresh.field_content = SnsPostChecks.timeline(CUSTOM + " visible Improve post");
        check(!new lk4.b(old, false).g0(new lk4.b(fresh, false)), "native content comparison must request an update");
        check(!measure.h(holder, new lk4.b(fresh, false), 0), "native m2.p must ignore same-identity body-only changes");
        check(measure.p0.n() == fresh && measure.fixtureContent.w == old
                        && measure.fixtureContent.fixtureCaption.equals("visible Improve post"),
                "holder model replacement must not masquerade as a caption write");
        check(fresh.W0().equals(CUSTOM + " visible Improve post") && old.W0().equals("visible Improve post"),
                "new/old main-content lazy values must remain independent");
        var forced = fresh.fixtureCopy(); forced.c2++;
        check(!new lk4.b(fresh, false).g0(new lk4.b(forced, false))
                        && !measure.h(holder, new lk4.b(forced, false), 0) && measure.fixtureLoads == 1,
                "forceUpdateFlag may change diff equality but must not override native m2.p");
        measure.fixtureRecycle();
        check(measure.h(holder, new lk4.b(forced, false), 0)
                        && measure.fixtureContent.fixtureCaption.equals(CUSTOM + " visible Improve post"),
                "recycling and rebinding must pick up the current cached caption");
        int writes = measure.fixtureContent.fixtureWrites;
        measure.t();
        check(measure.fixtureContent.fixtureSetTextCalls == 3 && measure.fixtureContent.fixtureWrites == writes,
                "ImproveContentView must skip an equal x/y caption after t is reached");
        System.out.println("PASS native caption contracts: content/force diff, same identity m2.p=false, model versus displayed text, independent W0, recycle control and equal-text view cache");
    }
    /** Current-page media regression; the 5504 production baseline reaches the final caption assertion. */
    private static void captionReload(int type) throws Throwable {
        var store = store(); long id = type == 1 ? 961 : 962; long rowid = type == 1 ? 62 : 63;
        try (var h = new Harness()) {
            h.config.put(SnsAntiRecallSettings.CUSTOM_MARK_ENABLED.id(), true);
            h.config.put(SnsAntiRecallSettings.CUSTOM_MARK_TEXT.id(), CUSTOM);
            h.apply(true, false);
            var source = new lk4.e(); var list = gatedList(store, source);
            var original = reloadSeed(store, list, id, rowid);
            original.field_type = type; original.field_createTime = 1700000000;
            store.rows.get(id).field_type = type; store.rows.get(id).field_createTime = original.field_createTime;
            // Baseline registration must not depend on the new m2.p hook existing.
            var classic = original.Z0();
            call(SnsInfo.class.getMethod("getTimeLine"), classic, new Object[0], args -> classic.getTimeLine());
            var measure = captionHolder(); var holder = new vv5.s0();
            measure.h(holder, new lk4.b(original, false), 0); list.fixtureCaptionView = measure;
            check(measure.fixtureContent.fixtureCaption.equals("visible Improve post"), "media caption was not initially displayed");
            var event = list.fixtureReload(source.fixtureSnapshot(store), zs3.l0.h);
            markWhileReloading(store, list, id);
            commit(list, event);
            await(() -> {
                drain(list);
                return classicShown(store, id).equals(CUSTOM + " visible Improve post");
            }, "media setup failed before UI binding: reload did not republish a fresh model");
            idle(h); drain(list);
            var current = list.o.get(0);
            check(current != original && current.field_snsId == id && current.systemRowid == rowid
                            && current.field_createTime == original.field_createTime && current.field_type == type,
                    "media replay lost identity, time or type before caption binding");
            check(current.W0().equals(CUSTOM + " visible Improve post")
                            && SnsWire.parse(store.d.contents.get(id)).text(5).equals(current.W0()),
                    "media DB/list model is not fresh before the caption assertion");
            check(list.fixtureCaptionNotifications == 1 && list.fixtureLastPayload == null
                            && measure.fixtureMeasures == 2 && measure.p0.n() == current,
                    "accepted content notification did not reach the same holder's m2.h with native null payload");
            String withoutScrolling = measure.fixtureContent.fixtureCaption;
            // Always run the observed scroll/recycle control before the final red/green assertion.
            measure.fixtureRecycle(); measure.h(holder, new lk4.b(current, false), 0);
            check(measure.fixtureContent.fixtureCaption.equals(CUSTOM + " visible Improve post"),
                    "media recycle control failed to display the current model");
            check(!changed(measure, new lk4.b(current, false)),
                    "video's later same-model change check forced a redundant native reload");
            check(store.writes.get() == 1 && store.d.attempts.get() == 1 && lk4.g.posted == 2
                            && list.fixtureCommits == 2 && list.fixtureApplied == 1,
                    "caption bind introduced an extra CAS, event or UPDATE loop");
            check(h.errors.isEmpty(), "media caption errors " + h.errors);
            check(withoutScrolling.equals(CUSTOM + " visible Improve post"),
                    "same visible media holder kept the old caption after successful reload/UPDATE (type=" + type
                            + "); DB/list model and m2.h are fresh, and recycle/rebind displays the hint");
        }
        check(RuntimeHookChecks.hooks.isEmpty(), "media caption owner leaked hooks");
        System.out.println("PASS visible media caption type=" + type + ": real CAS/Z7/reload continuation, native null notification, same-holder p/h/s/t and independent displayed text without scrolling");
    }
    private static void captionGateBoundaries() throws Throwable {
        var store = store();
        try (var h = new Harness()) {
            h.apply(true, false);
            var old = cache(store, 963); old.systemRowid = 64; old.field_createTime = 1700000000;
            for (int mode = 0; mode < 14; mode++) {
                var before = old.fixtureCopy(); var after = old.fixtureCopy();
                after.field_content = SnsPostChecks.timeline("changed caption");
                var measure = new fk4.m2(); measure.p0 = new lk4.b(before, false);
                if (mode == 0) after.field_content = before.field_content.clone();
                if (mode == 1) { after.field_content = before.field_content.clone(); after.field_attrBuf = snapshot(963, 1, node(1, "comment only")).toByteArray(); }
                if (mode == 2) after.ad = true;
                if (mode == 3) after.field_type = 0;
                if (mode == 4) before.field_snsId = after.field_snsId = 0;
                if (mode == 5) { after.field_snsId++; measure.fixturePResult = false; }
                if (mode == 6) after.field_content = null;
                if (mode == 7) before.field_content = null;
                if (mode == 8) after.field_content = new byte[256 * 1024 + 1];
                if (mode == 9) before.field_content = new byte[256 * 1024 + 1];
                if (mode == 10) measure.p0 = null;
                if (mode == 11) after.field_type = 999;
                if (mode == 12) before.ad = true;
                if (mode == 13) measure.fixturePResult = true;
                check(changed(measure, new lk4.b(after, false)) == (mode == 10 || mode == 13),
                        "caption gate forced unchanged/comment/ad/type/id/body boundary mode " + mode);
                check(measure.fixturePCalls == 1, "caption gate called the native body more than once mode " + mode);
            }
            var measure = new fk4.m2(); measure.p0 = new lk4.b(old, false);
            var failure = new IllegalStateException("native m2.p failure"); measure.fixturePFailure = failure;
            try { changed(measure, new lk4.b(old.fixtureCopy(), false)); throw new AssertionError("native caption exception swallowed"); }
            catch (IllegalStateException actual) { check(actual == failure && measure.fixturePCalls == 1, "caption gate changed native exception identity or call count"); }
            var method = changeCheck(); var saved = RuntimeHookChecks.hooks.get(method);
            check(saved != null, "current production caption gate was not installed");
            var after = old.fixtureCopy(); after.field_content = SnsPostChecks.timeline("closed-generation caption");
            var closed = new fk4.m2(); closed.p0 = new lk4.b(old, false);
            h.apply(false, false);
            check(Boolean.FALSE.equals(call(saved, method, closed, new Object[]{new lk4.b(after, false)}, args -> closed.p((lk4.b) args[0])))
                            && closed.fixturePCalls == 1,
                    "closed-generation caption callback forced a stale bind or repeated its native body");
            check(h.errors.isEmpty(), "caption gate boundary errors " + h.errors);
        }
        check(RuntimeHookChecks.hooks.isEmpty(), "caption gate boundaries leaked hooks");
        System.out.println("PASS caption gate boundaries: unchanged/comment-only, ad/type/id0/cross-id, null/oversized bodies, original true/exception once and closed-generation callback");
    }

    private static void captionInstallFailure() throws Throwable {
        var target = changeCheck();
        var base = RuntimeHookChecks.api();
        boolean[] fail = {true};
        var api = (io.github.libxposed.api.XposedInterface) java.lang.reflect.Proxy.newProxyInstance(
                SnsImproveChecks.class.getClassLoader(), new Class<?>[]{io.github.libxposed.api.XposedInterface.class},
                (self, method, args) -> {
                    if (fail[0] && method.getName().equals("hook") && args[0].equals(target))
                        throw new IllegalStateException("m2.p installation");
                    try { return method.invoke(base, args); }
                    catch (java.lang.reflect.InvocationTargetException failure) { throw failure.getCause(); }
                });
        store();
        try (var h = new Harness(api)) {
            h.config.put(SnsAntiRecallSettings.ENABLED.id(), true);
            h.registry.apply(h.config, 3180);
            check("FAILED".equals(h.registry.states().get(SnsAntiRecallSettings.ID)) &&
                            RuntimeHookChecks.hooks.isEmpty() && !h.errors.isEmpty(),
                    "m2.p installation failure did not roll back its partial generation");
            fail[0] = false;
            h.apply(true, false);
            check(RuntimeHookChecks.hooks.containsKey(target), "m2.p installation did not recover after rollback");
        }
        check(RuntimeHookChecks.hooks.isEmpty(), "recovered caption installation leaked hooks");
        System.out.println("PASS exact m2.p installation failure rolls back the partial generation and recovers without leaked hooks");
    }

    public static void main(String[] args) throws Throwable {
        if (args.length == 1 && args[0].equals("caption-photo")) { captionReload(1); return; }
        if (args.length == 1 && args[0].equals("caption-video")) { captionReload(15); return; }
        if (args.length == 1 && args[0].equals("caption-contract")) { captionContracts(); captionGateBoundaries(); captionInstallFailure(); return; }
        if (args.length == 1 && args[0].equals("caption")) { captionContracts(); captionGateBoundaries(); captionInstallFailure(); captionReload(1); captionReload(15); return; }
        if (args.length == 1 && args[0].equals("reload")) {
            reloadCommit();
            reloadBoundaries();
            return;
        }
        if (args.length == 0 || args[0].equals("read")) pageRead();
        if (args.length == 0 || args[0].equals("notify")) detachedNotification();
        if (args.length == 0) {
            unavailablePage();
            publicationBoundaries();
            lostCas();
            reloadCommit();
            reloadBoundaries();
            captionContracts();
            captionGateBoundaries(); captionInstallFailure();
            captionReload(1);
            captionReload(15);
            for (int cycle = 0; cycle < 20; cycle++) pageRead();
        }
        check(RuntimeHookChecks.hooks.isEmpty(), "Improve owner leaked hooks");
        System.out.println("PASS Improve native-reader-only/detail/CAS/MVVM independent page; refusal/restore/ad/dedup, event/legacy failures, close/account/database/CAS races and 20 reopen cycles");
    }
}