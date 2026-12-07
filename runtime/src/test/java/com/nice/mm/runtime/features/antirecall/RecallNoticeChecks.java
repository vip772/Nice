package com.nice.mm.runtime.features.antirecall;
import com.nice.mm.core.feature.FeatureContext;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
/** Drives the real task drain with local/server aliases of one recall. */
public final class RecallNoticeChecks {
    public static void run(FeatureContext context) throws Exception {
        CountDownLatch first = new CountDownLatch(1), release = new CountDownLatch(1), done = new CountDownLatch(2);
        AtomicInteger concurrent = new AtomicInteger(), peak = new AtomicInteger(), inserted = new AtomicInteger();
        boolean[] exists = {false};
        RecallNotices notices = new RecallNotices(context, (talker,id,identity,local,replacement,time) -> {
            int running = concurrent.incrementAndGet(); peak.accumulateAndGet(running, Math::max);
            try {
                if (!exists[0]) {
                    first.countDown();
                    if (!release.await(5,TimeUnit.SECONDS)) throw new AssertionError("release timeout");
                    exists[0] = true; inserted.incrementAndGet();
                }
            } finally { concurrent.decrementAndGet(); done.countDown(); }
        });
        notices.enqueueLocal("room@chatroom",42,"你撤回了一条消息");
        if (!first.await(5,TimeUnit.SECONDS)) throw new AssertionError("first timeout");
        notices.enqueue("room@chatroom",91,"你撤回了一条消息");
        // A queued alias must not consume a second worker or enter persistence concurrently.
        if (done.getCount() != 2 || concurrent.get() != 1) throw new AssertionError("alias entered early");
        release.countDown();
        if (!done.await(5,TimeUnit.SECONDS) || peak.get()!=1 || inserted.get()!=1)
            throw new AssertionError("concurrent local/server recall insert");
        System.out.println("PASS: recall notice single-drain local/server aliases: serialized persistence, one insert, two completions");
    }
    /** Restart with persisted marks, account unavailable at install, then ready on resume. */
    public static void recovery(FeatureContext context) throws Exception {
        var directory = java.nio.file.Files.createTempDirectory("nice-recall-recovery-").toFile();
        var db = gp0.j1.store.f;
        db.reset();
        // Persist in a genuinely closed generation; a manual records.close() does not release
        // its context-owned cache reservation, and two full owners are not a production path.
        try (var seed = new RecallSchedulingChecks.Harness()) {
            var records = new com.nice.mm.runtime.platform.RecallRecords(seed.context, () -> directory);
            records.account("one");
            records.mark("room", 42, 91);
        }
        var restored = new com.nice.mm.runtime.platform.RecallRecords(context, () -> directory);
        var recovery = new RecallNotices(context, RecallNoticeChecks.class.getClassLoader(), restored, null);
        var state = RecallNotices.class.getDeclaredField("loadingRecords");
        state.setAccessible(true);
        var loading = (java.util.concurrent.atomic.AtomicBoolean) state.get(recovery);
        try {
            db.account = "";
            recovery.loadRecords();
            awaitRecovery(loading);
            if (restored.contains("room",42,91)) throw new AssertionError("not ready");
            db.account = "one";
            recovery.loadRecords();
            awaitRecovery(loading);
            if (!restored.contains("room",42,91) || db.inserts != 0)
                throw new AssertionError("resume must restore without new recall");
            db.account = "two";
            recovery.loadRecords();
            awaitRecovery(loading);
            if (restored.contains("room",42,91)) throw new AssertionError("account isolation");
            db.account = "one";
            recovery.loadRecords();
            awaitRecovery(loading);
            if (!restored.contains("room",0,91)) throw new AssertionError("account return");
        } finally {
            restored.close();
            for (var file : directory.listFiles()) java.nio.file.Files.delete(file.toPath());
            java.nio.file.Files.delete(directory.toPath());
            db.reset();
        }
        System.out.println("PASS: production recall recovery: unavailable startup, resume restores persisted marks without revoke/notice insertion, account switch and return");
    }
    private static void awaitRecovery(java.util.concurrent.atomic.AtomicBoolean loading) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (loading.get() && System.nanoTime() < deadline) Thread.sleep(1);
        if (loading.get()) throw new AssertionError("recovery timeout");
    }
    /** A real new feature generation owns fresh scoped hooks; do not construct duplicate scopes in one context. */
    public static void reopened(FeatureContext context) throws Exception {
        var db = gp0.j1.store.f;
        int before = db.inserts;
        var notices = new RecallNotices(context, RecallNoticeChecks.class.getClassLoader());
        var insert = RecallNotices.class.getDeclaredMethod("insert",String.class,long.class,String.class,boolean.class,String.class,long.class);
        insert.setAccessible(true);
        context.submit(() -> {
            try { insert.invoke(notices,"room",42L,"Nice_anti_recall_local_42",true,"你撤回了一条消息",2000L); }
            catch (Exception failure) { throw new AssertionError(failure); }
        }).get(5, TimeUnit.SECONDS);
        if (db.inserts != before) throw new AssertionError("persisted replay in new generation");
        System.out.println("PASS: recall persisted identity replay in a fresh feature generation: no duplicate native notice");
    }
    public static void persistent(FeatureContext context) throws Exception {
        var db = gp0.j1.store.f; db.reset();
        com.tencent.mm.storage.e9.migratedReserved = true;
        var ignored = new com.tencent.mm.storage.e9(); ignored.r1("ignored");
        if (ignored.field_reserved != null || ignored.q) throw new AssertionError("migration fixture");
        com.tencent.mm.storage.e9.reservedSetterCalls = 0;
        var notices = new RecallNotices(context, RecallNoticeChecks.class.getClassLoader());
        var insert = RecallNotices.class.getDeclaredMethod("insert",String.class,long.class,String.class,boolean.class,String.class,long.class);
        insert.setAccessible(true);
        java.util.function.BiConsumer<RecallNotices,String> invoke = (owner,room) -> {
            try { insert.invoke(owner,room,42L,"Nice_anti_recall_local_42",true,"你撤回了一条消息",2000L); }
            catch (Exception failure) { throw new AssertionError(failure); }
        };
        CountDownLatch done = new CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<Throwable> error = new java.util.concurrent.atomic.AtomicReference<>();
        context.submit(() -> {
            try {
                invoke.accept(notices,"room");
                if (!"你撤回了上一条消息".equals(xw3.l.last.field_content)) throw new AssertionError("PL self notice");
                if(db.inserts!=1 || !"Nice_anti_recall_local_42".equals(db.reserved.get("one:room"))) throw new AssertionError("local identity");
                // Completed replay must not depend on another successful notice read.
                db.hideNotices=true; db.server=92; invoke.accept(notices,"room");
                if(db.inserts!=1) throw new AssertionError("completed replay");
                try { insert.invoke(notices,"room",92L,"Nice_anti_recall_92",false,"你撤回了一条消息",2000L); }
                catch(Exception failure) { throw new AssertionError(failure); }
                if(db.inserts!=1) throw new AssertionError("server alias");
                db.hideNotices=false;
                db.account="two"; invoke.accept(notices,"room");
                if(db.inserts!=2) throw new AssertionError("account reset");
                for(int i=0;i<70;i++) invoke.accept(notices,"room"+i);
                if(db.inserts!=72) throw new AssertionError("capacity reuse");
                invoke.accept(notices,"room0");
                if(db.inserts!=72) throw new AssertionError("eviction persistence");
                if(com.tencent.mm.storage.e9.reservedSetterCalls!=0) throw new AssertionError("virtual reserved setter invoked");
            } catch(Throwable failure) { error.set(failure); } finally { done.countDown(); }
        });
        if(!done.await(10,TimeUnit.SECONDS)) throw new AssertionError("persist timeout");
        if(error.get()!=null) throw new AssertionError(error.get());
        System.out.println("PASS: real RecallNotices persistence path: local identity, server change, completed replay, account reset, 64 completed eviction");
    }
}