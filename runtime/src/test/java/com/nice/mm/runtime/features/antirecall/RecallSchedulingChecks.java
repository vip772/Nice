package com.nice.mm.runtime.features.antirecall;

import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.platform.RecallRecords;
import java.lang.reflect.Executable;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** Production queue/core owners; explicit host DB and FeatureResources ports, never device acceptance. */
public final class RecallSchedulingChecks {
    private RecallSchedulingChecks() { }
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    private static Object state(RecallNotices notices, String name) throws Exception {
        var field = RecallNotices.class.getDeclaredField(name); field.setAccessible(true); return field.get(notices);
    }
    private static void until(BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < end) Thread.sleep(1);
        check(condition.getAsBoolean(), "drain timeout");
    }
    private static void uninterruptibly(CountDownLatch release) {
        boolean interrupted = false;
        for (;;) { try { release.await(); break; } catch (InterruptedException ignored) { interrupted = true; } }
        if (interrupted) Thread.currentThread().interrupt();
    }
    static final class Harness implements AutoCloseable {
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 1, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(8), new ThreadPoolExecutor.AbortPolicy());
        final com.nice.mm.runtime.RuntimeServices hooks = new com.nice.mm.runtime.RuntimeServices(
                com.nice.mm.runtime.RuntimeHookChecks.api(), errors::add);
        final ResourceBudget bytes = new ResourceBudget(Map.of("anti_recall", 1024L * 1024));
        final ResourceBudget entries = new ResourceBudget(Map.of("anti_recall", 64L));
        final FeatureRegistry registry;
        final Path directory;
        FeatureContext context;
        TaskOwner owner;
        Harness() throws Exception {
            directory = Files.createTempDirectory("nice-recall-scheduling-");
            var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals("anti_recall")).findFirst().orElseThrow();
            var schema = FeatureDefinitions.schema(List.of(definition));
            FeatureResources resources = new FeatureResources() {
                public TaskOwner tasks(String id, Consumer<Throwable> report) {
                    owner = new TaskOwner(executor, definition.budget().taskSlots(), report); return owner;
                }
                public <K,V> BudgetCache<K,V> cache(String id) { return new BudgetCache<>(bytes, entries, id, definition.budget().cacheEntries()); }
                public AutoCloseable own(String id, AutoCloseable handle) throws Exception { return hooks.own(id, handle); }
                public ScopedHook scoped(Executable method, String id) throws Exception { return hooks.scoped(method, id); }
                public AutoCloseable observe(Executable method, String id, Consumer<Executable> action) { throw new UnsupportedOperationException(); }
            };
            registry = new FeatureRegistry(schema, resources, "com.tencent.mm", errors::add);
            registry.register(definition, value -> context = value);
            var config = new HashMap<String,Object>(schema.defaults());
            config.put(AntiRecallSettings.ENABLED.id(), true);
            config.put(AntiRecallSettings.NOTICE.id(), true);
            config.put(AntiRecallSettings.KEEP_SELF.id(), true);
            registry.apply(config, 3180);
            check(context != null && context.isActive(), "fixture admission");
        }
        CountDownLatch blockWorker() throws Exception {
            var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
            executor.execute(() -> { entered.countDown(); uninterruptibly(release); });
            check(entered.await(5, TimeUnit.SECONDS), "worker fixture timeout"); return release;
        }
        void idle(RecallNotices notices) throws Exception {
            until(() -> owner == null || owner.size() == 0);
            until(() -> { try { return !(boolean) state(notices, "draining"); } catch (Exception failure) { throw new AssertionError(failure); } });
        }
        @Override public void close() throws Exception {
            registry.close(); executor.shutdownNow();
            check(executor.awaitTermination(5, TimeUnit.SECONDS), "worker did not exit");
            registry.close(); hooks.close();
            check(entries.used() == 0 && bytes.used() == 0, "retained budget after exit/cleanup");
            try (var files = Files.list(directory)) { for (Path path : files.toList()) Files.delete(path); }
            Files.delete(directory);
        }
    }
    public static void main(String[] ignored) throws Exception {
        RecallBurstChecks.run();
        burstAndRecovery(); rejectionRollback(); runningClose(); failedInsertion(); completedBudget();
        for (int cycle = 0; cycle < 20; cycle++) prestartCancellation();
        System.out.println("PASS recall scheduling: 64 notices + coalesced recovery use one task; explicit count/bytes/refused task rollback; retry; pre-start cancellation 20 cycles; running-close actual-exit accounting; 64 completed identities share one charged slot; failure releases identity");
    }
    private static void burstAndRecovery() throws Exception {
        try (var h = new Harness()) {
            var db = gp0.j1.store.f; db.reset();
            var records = new RecallRecords(h.context, () -> h.directory.toFile());
            var notices = new RecallNotices(h.context, RecallSchedulingChecks.class.getClassLoader(), records, null);
            CountDownLatch release = h.blockWorker();
            try {
                for (int i = 0; i < 64; i++) notices.enqueueLocal("room" + i, 42, "你撤回了一条消息");
                notices.loadRecords(); notices.loadRecords();
                check(h.owner.size() == 1, "one admitted drain, not one task per notice");
                check(((Collection<?>) state(notices, "queue")).size() == 64, "64 notices retained");
                try { notices.enqueueLocal("overflow", 42, ""); throw new AssertionError("65th admitted"); }
                catch (RejectedExecutionException expected) { }
            } finally { release.countDown(); }
            h.idle(notices);
            check(db.inserts == 64 && records.contains("room0",42,91), "recovery and notices execute");
            check(!((java.util.concurrent.atomic.AtomicBoolean) state(notices, "loadingRecords")).get(), "recovery flag reset");
            // A full 64-room digest cache must coexist with the notice state and unrelated slots.
            check(h.entries.used() == 2 && h.bytes.used() == 764928, "record/scratch/digests and notice state use two charged slots");
            var hashes = RecallRecords.class.getDeclaredField("hashes"); hashes.setAccessible(true);
            check(((Map<?, ?>) hashes.get(records)).size() == 64, "64 room digests retained");
            try (BudgetCache<String, Boolean> other = h.context.cache()) {
                for (int i = 0; i < 62; i++) other.put("other" + i, true, 128);
                check(records.contains("room63",42,91) && records.contains("room0",42,91), "records readable at shared slot cap");
                check(!records.contains("new-room",42,91) && records.contains("room0",42,91), "digest cache rollover preserves records");
                check(h.entries.used() == 64 && ((Map<?, ?>) hashes.get(records)).size() == 2, "digest cache bounded without per-room slots");
                check(!records.contains("x".repeat(257),42,91) && ((Map<?, ?>) hashes.get(records)).size() == 2, "oversize room not retained");
            }
            check(h.errors.isEmpty(), "self-saturation diagnostics: " + h.errors);
            for (int i = 0; i < 20; i++) { notices.enqueueLocal("next" + i,42,""); h.idle(notices); }
            check(db.inserts == 84 && h.errors.isEmpty(), "drain handoff/reuse");
            records.close();
            check(((Map<?, ?>) hashes.get(records)).isEmpty(), "digest cache cleared on close");
        }
    }
    private static void prestartCancellation() throws Exception {
        try (var h = new Harness()) {
            var records = new RecallRecords(h.context, () -> h.directory.toFile());
            var notices = new RecallNotices(h.context, RecallSchedulingChecks.class.getClassLoader(), records, null);
            CountDownLatch release = h.blockWorker();
            try {
                notices.enqueueLocal("room",42,""); notices.loadRecords();
                h.registry.close();
                check(h.owner.size() == 0 && notices.cleanupComplete(), "cancelled task must signal afterExit");
                check(((Collection<?>) state(notices, "pending")).isEmpty() && (long) state(notices, "pendingBytes") == 0, "cancelled pending identity/bytes");
                check(!((java.util.concurrent.atomic.AtomicBoolean) state(notices, "loadingRecords")).get(), "cancelled recovery flag");
                notices.enqueueLocal("late",42,""); notices.loadRecords();
                check(h.owner.size() == 0 && h.errors.isEmpty(), "late callbacks do not resubmit");
            } finally { release.countDown(); }
        }
    }
    private static void rejectionRollback() throws Exception {
        try (var h = new Harness()) {
            var records = new RecallRecords(h.context, () -> h.directory.toFile());
            var notices = new RecallNotices(h.context, RecallSchedulingChecks.class.getClassLoader(), records, null);
            CountDownLatch release = h.blockWorker();
            try {
                for (int i = 0; i < 4; i++) h.context.submit(() -> { });
                try { notices.enqueueLocal("retry",42,""); throw new AssertionError("external owner saturation accepted"); }
                catch (RejectedExecutionException expected) { }
                notices.loadRecords();
                check(h.errors.size() == 1 && h.errors.get(0) instanceof RejectedExecutionException, "real capacity failure remains visible");
                check(((Collection<?>) state(notices, "pending")).isEmpty() && ((Collection<?>) state(notices, "queue")).isEmpty(), "rejected payload rolled back");
                check(!((java.util.concurrent.atomic.AtomicBoolean) state(notices, "loadingRecords")).get() && (long) state(notices, "pendingBytes") == 0, "rejected recovery/bytes rolled back");
            } finally { release.countDown(); }
            until(() -> h.owner.size() == 0);
            notices.enqueueLocal("retry",42,""); notices.loadRecords(); h.idle(notices);
            check(h.errors.size() == 1 && ((Collection<?>) state(notices, "pending")).isEmpty(), "same identity retry after rejection");
        }
    }
    private static void runningClose() throws Exception {
        try (var h = new Harness()) {
            var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
            var notices = new RecallNotices(h.context, (room,id,identity,local,text,time) -> { entered.countDown(); uninterruptibly(release); });
            try {
                notices.enqueueLocal("room",42,""); check(entered.await(5, TimeUnit.SECONDS), "entered insertion");
                notices.enqueueLocal("queued",42,""); h.registry.close();
                check(!notices.cleanupComplete() && h.owner.size() == 1 && h.bytes.used() == 65536, "running cancellation must retain state and charge");
                check(((Collection<?>) state(notices, "queue")).isEmpty() && ((Collection<?>) state(notices, "pending")).size() == 1 && (long) state(notices, "pendingBytes") == 264, "close discards queued work but retains executing identity/bytes");
            } finally { release.countDown(); }
            h.idle(notices); check(notices.cleanupComplete() && h.bytes.used() == 0 && (long) state(notices, "pendingBytes") == 0 && h.errors.isEmpty(), "actual exit releases state");
        }
    }
    private static void failedInsertion() throws Exception {
        try (var h = new Harness()) {
            var calls = new java.util.concurrent.atomic.AtomicInteger();
            var notices = new RecallNotices(h.context, (room,id,identity,local,text,time) -> { if (calls.incrementAndGet() == 1) throw new IllegalStateException("fixture"); });
            notices.enqueueLocal("room",42,""); h.idle(notices);
            notices.enqueueLocal("room",42,""); h.idle(notices);
            check(calls.get() == 2 && h.errors.size() == 1 && (long) state(notices, "pendingBytes") == 0 && ((Collection<?>) state(notices, "pending")).isEmpty(), "failed insertion not stranded");
        }
    }
    private static void completedBudget() throws Exception {
        try (var h = new Harness()) {
            var db = gp0.j1.store.f; db.reset();
            var notices = new RecallNotices(h.context, RecallSchedulingChecks.class.getClassLoader());
            BudgetCache<String,Boolean> other = h.context.cache();
            for (int i = 0; i < 63; i++) other.put("other" + i, true, 128);
            for (int i = 0; i < 70; i++) { notices.enqueueLocal("room" + i,42,""); h.idle(notices); }
            check(db.inserts == 70 && ((Collection<?>) state(notices, "handled")).size() == 64, "completed capacity reuse");
            check(h.entries.used() == 64 && h.errors.isEmpty(), "completed ring does not consume unbudgeted slots");
            try { other.put("overflow",true,128); throw new AssertionError("cache boundary not enforced"); }
            catch (RejectedExecutionException expected) { }
        }
    }
}
