package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import java.io.IOException;
import java.lang.reflect.Executable;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** Real shared primitives with an in-memory physical host hook. */
public final class FeatureContextChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    @FunctionalInterface private interface Action { void run() throws Exception; }
    private static void reject(Action action) throws Exception {
        try { action.run(); }
        catch (IllegalArgumentException | IllegalStateException | RejectedExecutionException expected) { return; }
        throw new AssertionError("Expected rejection");
    }
    static final class Services implements FeatureResources, AutoCloseable {
        final com.nice.mm.core.host.HostCapabilities capabilities = new com.nice.mm.core.host.HostCapabilities(4, 4);
        @Override public <T extends AutoCloseable> com.nice.mm.core.host.CapabilityLease<T> capability(
                com.nice.mm.core.host.CapabilityKey<T> key) throws Exception { return capabilities.acquire(key); }
        final AtomicInteger recoveries = new AtomicInteger();
        @Override public void requestReinstallation(String feature) { recoveries.incrementAndGet(); }
        final SharedTasks tasks = new SharedTasks(1, 2, 4);
        final Map<String, TaskOwner> owners = new HashMap<>();
        final ResourceBudget handles = new ResourceBudget(4, 2, 4);
        final ResourceBudget bytes = new ResourceBudget(32, 16, 4);
        final Map<Executable, Consumer<Executable>> dispatch = new HashMap<>();
        final SharedHooks<Executable, Executable> hooks = new SharedHooks<>(2, 4, 2, 4, (key, callback) -> {
            dispatch.put(key, callback);
            return () -> dispatch.remove(key);
        }, error -> { throw new AssertionError(error); });
        @Override public TaskOwner tasks(String id, Consumer<Throwable> errors) {
            TaskOwner owner = tasks.open(id, 2, errors);
            owners.put(id, owner);
            return owner;
        }
        void awaitTaskExit(String id) {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            TaskOwner owner = owners.get(id);
            while (owner.size() != 0 && System.nanoTime() < deadline) Thread.yield();
            check(owner.size() == 0);
        }
        @Override public <K,V> BudgetCache<K,V> cache(String id) { return new BudgetCache<>(bytes, id, 2); }
        @SuppressWarnings("try")
        @Override public AutoCloseable own(String id, AutoCloseable handle) throws Exception {
            AutoCloseable permit;
            try { permit = handles.reserve(id, 1); }
            catch (RuntimeException failure) { handle.close(); throw failure; }
            return new DeferredCleanup() {
                private boolean closed;
                @Override public synchronized void close() throws Exception {
                    if (closed) return;
                    handle.close();
                    if (handle instanceof DeferredCleanup deferred && !deferred.cleanupComplete()) return;
                    permit.close();
                    closed = true;
                }
                @Override public synchronized boolean cleanupComplete() { return closed; }
            };
        }
        @Override public AutoCloseable observe(Executable method, String id, Consumer<Executable> callback) throws Exception {
            return hooks.subscribe(method, id, callback);
        }
        final Map<Executable,FeatureInterceptor> modifying = new HashMap<>();
        @Override public AutoCloseable modify(Executable method, String id, FeatureInterceptor callback) {
            if (modifying.size() >= 1) throw new RejectedExecutionException("Fixture physical budget");
            modifying.put(method, callback);
            return () -> modifying.remove(method);
        }
        @Override public void close() { capabilities.close(); tasks.close(); hooks.close(); }
    }
    static FeatureResources resources() { return new Services(); }
    private static final SettingKey<Boolean> ENABLED = new SettingKey<>(
            "sample.enabled", "sample", Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    private static final SettingKey<String> TEXT = new SettingKey<>(
            "sample.text", "sample", String.class, "", 1, BackupPolicy.INCLUDE, value -> true);
    private static FeatureDefinition definition(int capacity) {
        return new FeatureDefinition("sample", "Sample", "test", "sample", ENABLED, List.of(ENABLED, TEXT),
                Set.of("com.tencent.mm"), Set.of(3180L), capacity);
    }
    public static void observed() { }
    private static void quoteCleanupHooksSurviveInvalidation() throws Exception {
        var definition = new FeatureDefinition(QuoteXiaoweiSettings.ID, QuoteXiaoweiSettings.TITLE, "test",
                QuoteXiaoweiSettings.ROUTE, QuoteXiaoweiSettings.ENABLED, QuoteXiaoweiSettings.ALL_SETTINGS,
                Set.of("com.tencent.mm"), Set.of(3220L), 8);
        var schema = FeatureDefinitions.schema(List.of(definition));
        var enabled = new HashMap<String, Object>(schema.defaults());
        enabled.put(QuoteXiaoweiSettings.ENABLED.id(), true);
        var method = FeatureContextChecks.class.getMethod("observed");
        var calls = new AtomicInteger();
        var installs = new AtomicInteger();
        var proceed = new AtomicInteger();
        var failures = new ArrayList<Throwable>();
        boolean[] detached = {false};
        FeatureContext[] owner = {null};
        var ownObject = new Object();
        class Invocation implements FeatureInvocation {
            final Object receiver;
            Invocation(Object receiver) { this.receiver = receiver; }
            public Object receiver() { return receiver; }
            public int argumentCount() { return 0; }
            public Object argument(int index) { throw new IndexOutOfBoundsException(); }
            public void argument(int index, Object value) { throw new IndexOutOfBoundsException(); }
            public Object proceed() { proceed.incrementAndGet(); return "host"; }
            public Object proceedWith(Object target, Object[] arguments) { throw new AssertionError(); }
        }
        try (Services services = new Services()) {
            var registry = new FeatureRegistry(schema, services, "com.tencent.mm", failures::add);
            registry.register(definition, context -> {
                installs.incrementAndGet(); owner[0] = context;
                context.quoteXiaoweiCleanupModification(method, call -> {
                    if (call.receiver() != ownObject) return call.proceed();
                    calls.incrementAndGet();
                    return "owned";
                }, () -> detached[0]);
            });
            registry.apply(enabled, 3220L);
            FeatureInterceptor callback = services.modifying.get(method);
            try {
                check(callback.invoke(new Invocation(ownObject)).equals("owned"));
                registry.close();
                check(!owner[0].isActive() && services.modifying.size() == 1);
                check(callback.invoke(new Invocation(ownObject)).equals("owned"));
                check(callback.invoke(new Invocation(new Object())).equals("host"));
                check(calls.get() == 2 && proceed.get() == 1);
                registry.apply(enabled, 3220L);
                check(installs.get() == 1 && services.modifying.size() == 1);
                reject(() -> owner[0].quoteXiaoweiCleanupModification(method, call -> call.proceed(), () -> true));
                detached[0] = true;
                registry.close(); registry.close();
                check(services.modifying.isEmpty());
                check(callback.invoke(new Invocation(ownObject)).equals("host"));
                check(calls.get() == 2 && proceed.get() == 2);
                registry.apply(enabled, 3220L);
                check(installs.get() == 2);
                registry.close();
            } catch (Throwable failure) { throw new AssertionError(failure); }
            check(failures.isEmpty());
            var other = definition(8);
            var otherSchema = FeatureDefinitions.schema(List.of(other));
            var otherOn = new HashMap<String, Object>(otherSchema.defaults());
            otherOn.put(ENABLED.id(), true);
            var otherRegistry = new FeatureRegistry(otherSchema, services, "com.tencent.mm", failures::add);
            otherRegistry.register(other, context -> {
                reject(() -> context.quoteXiaoweiCleanupModification(method, call -> call.proceed(), () -> true));
                reject(() -> context.quoteXiaoweiTurns(child -> {}));
            });
            otherRegistry.apply(otherOn, 3180L);
            check(services.modifying.isEmpty());
            otherRegistry.close();
        }
        System.out.println("PASS quote cleanup hooks: owned receipts after invalidation, foreign passthrough, charged tail and blocked reinstall");
    }
    private static void quoteTurnOwnership() throws Exception {
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(QuoteXiaoweiSettings.ID))
                .findFirst().orElseThrow();
        var schema = FeatureDefinitions.schema(List.of(definition));
        var config = new HashMap<String, Object>(schema.defaults());
        config.put(QuoteXiaoweiSettings.ENABLED.id(), true);
        var method = FeatureContextChecks.class.getMethod("observed");
        var failures = new ArrayList<Throwable>();
        var turns = new ArrayList<FeatureContext>();
        boolean[] release = {false};
        try (Services services = new Services();
             var registry = new FeatureRegistry(schema, services, "com.tencent.mm", failures::add)) {
            registry.register(definition, parent -> {
                parent.modify(method, FeatureInvocation::proceed);
                parent.quoteXiaoweiTurns(child -> {
                    reject(() -> child.quoteXiaoweiTurns(nested -> {}));
                    turns.add(child);
                    child.own(new DeferredCleanup() {
                        public void close() { }
                        public boolean cleanupComplete() { return release[0]; }
                    });
                    for (int i = 1; i < definition.resourceLimit() - 2; i++) child.cache();
                    reject(() -> child.listen(() -> { throw new AssertionError("Exceeded child capacity"); }));
                    if (turns.size() == 2) throw new IOException("Partial turn installation");
                });
                reject(() -> parent.quoteXiaoweiTurns(child -> {}));
            });
            registry.apply(config, 3220L);
            var hook = services.modifying.get(method);
            check(hook != null && turns.size() == 1 && services.handles.used() == 1);
            turns.get(0).requestReinstallation();
            registry.apply(config, 3220L);
            check(!turns.get(0).isActive() && turns.size() == 1 && services.handles.used() == 1);
            check(services.modifying.get(method) == hook && registry.needsRecovery());
            release[0] = true; registry.apply(config, 3220L);
            check(turns.size() == 2 && !turns.get(1).isActive() && services.handles.used() == 0);
            check(failures.size() == 1 && failures.get(0) instanceof IOException && registry.needsRecovery());
            registry.apply(config, 3220L); turns.get(0).requestReinstallation();
            check(turns.size() == 3 && turns.get(2).isActive() && services.modifying.get(method) == hook);
            config.put(QuoteXiaoweiSettings.ENABLED.id(), false); registry.apply(config, 3220L);
            check(!turns.get(2).isActive() && services.modifying.isEmpty() && services.handles.used() == 0);
        }
        System.out.println("PASS quote turn capacity, pending cleanup, partial installation rollback, stale invalidation and independent disable");
    }
    private static void exitNotificationSurvivesClose() throws Exception {
        FeatureDefinition definition = definition(8);
        ConfigSchema schema = FeatureDefinitions.schema(List.of(definition));
        Map<String, Object> enabled = new HashMap<>(schema.defaults());
        enabled.put(ENABLED.id(), true);
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        CountDownLatch runningExited = new CountDownLatch(1), queuedExited = new CountDownLatch(1);
        AtomicInteger bodies = new AtomicInteger(), runningExits = new AtomicInteger(), queuedExits = new AtomicInteger();
        ConcurrentLinkedQueue<Throwable> failures = new ConcurrentLinkedQueue<>();
        FeatureContext[] current = {null};
        try (Services services = new Services()) {
            FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", failures::add);
            registry.register(definition, context -> current[0] = context);
            try {
                registry.apply(enabled, 3180L);
                FeatureContext context = current[0];
                Future<?> running = context.submit(() -> {
                    entered.countDown();
                    boolean interrupted = false;
                    for (;;) {
                        try { release.await(); break; }
                        catch (InterruptedException ignored) { interrupted = true; }
                    }
                    if (interrupted) Thread.currentThread().interrupt();
                }, () -> {
                    try {
                        check(!context.isActive() && !Thread.holdsLock(context));
                        check(services.owners.get(context.id()).size() == 0);
                        runningExits.incrementAndGet();
                    } finally { runningExited.countDown(); }
                });
                check(entered.await(5, TimeUnit.SECONDS));
                Future<?> queued = context.submit(bodies::incrementAndGet, () -> {
                    try {
                        check(!context.isActive() && !Thread.holdsLock(context));
                        check(services.owners.get(context.id()).size() == 1);
                        queuedExits.incrementAndGet();
                    } finally { queuedExited.countDown(); }
                });
                registry.close();
                int recovery = services.recoveries.get();
                context.requestCleanup();
                check(!context.isActive() && services.recoveries.get() == recovery + 1);
                context.requestReinstallation();
                check(services.recoveries.get() == recovery + 1); // Ordinary recovery still aborts only once.
                context.report(new IllegalStateException("inactive operation report"));
                check(failures.isEmpty());
                context.reportCleanup(new IllegalStateException("admitted cleanup failure"));
                check(failures.size() == 1 && failures.peek().getMessage().equals("admitted cleanup failure"));
                check(queuedExited.await(5, TimeUnit.SECONDS));
                check(running.isCancelled() && queued.isCancelled() && bodies.get() == 0);
                check(queuedExits.get() == 1 && runningExits.get() == 0);
                reject(() -> context.submit(bodies::incrementAndGet, queuedExits::incrementAndGet));
                check(queuedExits.get() == 1);
                release.countDown();
                check(runningExited.await(5, TimeUnit.SECONDS));
                check(runningExits.get() == 1 && failures.size() == 1
                        && failures.peek().getMessage().equals("admitted cleanup failure"));
                registry.close();
                check(runningExits.get() == 1 && queuedExits.get() == 1);
            } finally {
                release.countDown(); registry.close(); services.tasks.close();
                check(services.tasks.awaitTermination(5, TimeUnit.SECONDS));
            }
        }
        System.out.println("PASS: context work remains generation-guarded while admitted queued/running exit notifications survive close exactly once");
    }
    private static void deferredCapabilityExit() throws Exception {
        var definition = definition(8);
        var schema = FeatureDefinitions.schema(List.of(definition));
        var on = new HashMap<String, Object>(schema.defaults());
        on.put(ENABLED.id(), true);
        var key = new com.nice.mm.core.host.CapabilityKey<>("test.deferred.context", HostFoundationChecks.Service.class);
        final class Work implements DeferredCleanup {
            boolean closed, exited;
            public void close() { closed = true; }
            public boolean cleanupComplete() { return closed && exited; }
        }
        try (Services services = new Services()) {
            services.capabilities.register(key, HostFoundationChecks.Service::new);
            var owners = new ArrayList<Work>();
            var values = new ArrayList<HostFoundationChecks.Service>();
            var errors = new ArrayList<Throwable>();
            var registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
            registry.register(definition, context -> {
                var owner = new Work(); owners.add(owner); context.own(owner);
                values.add(context.capability(key, owner).get());
            });
            registry.apply(on, 3180L);
            registry.close();
            check(owners.get(0).closed && values.get(0).closed == 0 && services.handles.used() == 2);
            registry.apply(on, 3180L);
            check(owners.size() == 1 && values.get(0).closed == 0);
            owners.get(0).exited = true;
            registry.apply(on, 3180L);
            check(owners.size() == 2 && values.get(0).closed == 1 && values.get(1).closed == 0);
            owners.get(1).exited = true; registry.close(); registry.close();
            check(values.get(1).closed == 1 && services.handles.used() == 0);
        }
        try (Services services = new Services()) {
            var created = new ArrayList<HostFoundationChecks.Service>();
            services.capabilities.register(key, () -> { var value = new HostFoundationChecks.Service(); created.add(value); return value; });
            var errors = new ArrayList<Throwable>();
            var registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
            registry.register(definition, context -> {
                context.own(() -> { }); context.own(() -> { });
                context.capability(key, new Work());
            });
            registry.apply(on, 3180L); registry.close();
            check(created.size() == 1 && created.get(0).closed == 1 && services.handles.used() == 0 && !errors.isEmpty());
        }
        System.out.println("PASS deferred capability: entered-work exit, blocked reopen, close-once and unreceived lease rollback");
    }
    public static void main(String[] args) throws Exception {
        quoteCleanupHooksSurviveInvalidation();
        quoteTurnOwnership();
        deferredCapabilityExit();
        FeatureDefinition definition = definition(8);
        ConfigSchema schema = FeatureDefinitions.schema(List.of(definition));
        Map<String,Object> on = new HashMap<>(schema.defaults());
        on.put(ENABLED.id(), true); on.put(TEXT.id(), "restored");
        check(FeatureCatalog.enabled(List.of(definition.catalogEntry()), schema, on).size() == 1);
        reject(() -> FeatureDefinitions.schema(List.of(definition, definition)));
        reject(() -> new FeatureDefinition("other", "Other", "", "other", ENABLED, List.of(ENABLED),
                Set.of("com.tencent.mm"), Set.of(3180L), 2));
        try (Services service = new Services()) {
            var capabilityKey = new com.nice.mm.core.host.CapabilityKey<>("test.context", HostFoundationChecks.Service.class);
            service.capabilities.register(capabilityKey, HostFoundationChecks.Service::new);
            var registry = new FeatureRegistry(schema, service, "com.tencent.mm", failure -> { throw new AssertionError(failure); });
            var lease = new java.util.concurrent.atomic.AtomicReference<com.nice.mm.core.host.CapabilityLease<HostFoundationChecks.Service>>();
            registry.register(definition, context -> lease.set(context.capability(capabilityKey)));
            registry.apply(on, 3180L);
            HostFoundationChecks.Service value = lease.get().get();
            registry.close(); check(value.closed == 1); reject(() -> lease.get().get());
        }
        try (Services services = new Services()) {
            AtomicInteger installs = new AtomicInteger(), closed = new AtomicInteger(), callbacks = new AtomicInteger();
            List<Throwable> errors = new ArrayList<>();
            FeatureContext[] current = new FeatureContext[1];
            List<BudgetCache<String,String>> caches = new ArrayList<>();
            Executable method = FeatureContextChecks.class.getMethod("observed");
            FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
            registry.register(definition, context -> {
                installs.incrementAndGet(); current[0] = context;
                check(context.setting(TEXT).equals(on.get(TEXT.id())));
                context.own(closed::incrementAndGet);
                context.observe(method, event -> callbacks.incrementAndGet());
                BudgetCache<String,String> cache = context.cache(); caches.add(cache); cache.put("key", "value", 8);
                context.submit(callbacks::incrementAndGet).get(3, TimeUnit.SECONDS);
                // Future completion precedes TaskOwner.run() finally; reopen requires actual exit.
                services.awaitTaskExit(context.id());
            });
            registry.apply(on, 1); check(installs.get() == 0);
            registry.apply(on, 3180); registry.apply(on, 3180);
            check(installs.get() == 1 && services.bytes.used() == 8 && services.handles.used() == 1);
            Consumer<Executable> physical = services.dispatch.get(method);
            physical.accept(method); check(callbacks.get() == 2);
            FeatureContext old = current[0];
            Runnable late = old.guard(callbacks::incrementAndGet);
            on.put(ConfigSchema.LOGGING_ENABLED.id(), true); registry.apply(on, 3180);
            check(installs.get() == 1);
            on.put(TEXT.id(), "changed"); registry.apply(on, 3180);
            check(installs.get() == 2 && closed.get() == 1 && !old.isActive());
            late.run(); physical.accept(method); check(callbacks.get() == 3);
            reject(() -> old.submit(() -> {})); reject(() -> old.cache());
            reject(() -> old.listen(() -> { throw new AssertionError("Late registration"); }));
            reject(() -> old.own(closed::incrementAndGet)); check(closed.get() == 2);
            reject(() -> registry.register(definition, context -> {}));
            reject(() -> current[0].setting(ConfigSchema.LOGGING_ENABLED));
            byte[] backup = ConfigCodec.encode(schema, on, true);
            registry.close(); check(services.bytes.used() == 0 && services.handles.used() == 0);
            check(services.hooks.pointCount() == 0 && services.hooks.subscriptionCount() == 0);
            check(caches.stream().allMatch(cache -> cache.size() == 0));
            int before = callbacks.get(); late.run(); physical.accept(method); check(callbacks.get() == before);
            Map<String,Object> restored = ConfigCodec.decode(schema, backup, true);
            registry.apply(restored, 3180); check(installs.get() == 3 && current[0].setting(TEXT).equals("changed"));
            registry.close(); registry.close();
            check(errors.isEmpty() && services.handles.used() == 0);
            FeatureRegistry wrongProcess = new FeatureRegistry(schema, services, "com.tencent.mm:tools", errors::add);
            wrongProcess.register(definition, context -> { throw new AssertionError("Wrong process"); });
            wrongProcess.apply(on, 3180); wrongProcess.close();
            FeatureRegistry failing = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
            failing.register(definition(1), context -> {
                context.own(closed::incrementAndGet);
                context.own(closed::incrementAndGet);
            });
            failing.apply(on, 3180); check(errors.size() == 1 && services.handles.used() == 0);
            failing.close(); errors.clear();
            FeatureRegistry rollback = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
            rollback.register(definition, context -> {
                context.observe(method, event -> {});
                context.<String,String>cache().put("payload", "data", 16);
                context.listen(() -> closed::incrementAndGet);
                throw new IOException("Install failed");
            });
            rollback.apply(on, 3180);
            check(errors.size() == 1 && services.bytes.used() == 0 && services.handles.used() == 0);
            check(services.hooks.pointCount() == 0); rollback.close();
            errors.clear();
            FeatureRegistry paymentRollback = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
            FeatureContext[] failedContext = {null};
            paymentRollback.register(definition, context -> {
                failedContext[0] = context;
                var paymentHooks = new PaymentHookRegistry(context);
                paymentHooks.subscribe(method, false, ignored -> {});
                context.own(() -> {
                    var detached = new FutureTask<Void>(() -> { paymentHooks.close(); return null; });
                    Thread closer = new Thread(detached, "payment-registry-close-check");
                    closer.setDaemon(true);
                    closer.start();
                    detached.get(2, TimeUnit.SECONDS);
                });
                // Component catches installation failure. Session must still fail and unhook the first target.
                try { paymentHooks.subscribe(PaymentHookChecks.class.getMethod("second"), false, ignored -> {}); }
                catch (Exception expected) { }
                check(!context.isActive());
            });
            paymentRollback.apply(on, 3180);
            check(!failedContext[0].isActive() && services.modifying.isEmpty() && services.handles.used()==0);
            check(errors.size()==1);
            paymentRollback.close();
            var payment = FeatureDefinitions.all().stream().filter(d -> d.id().equals(AutoRedPacketSettings.ID)).findFirst().orElseThrow();
            var paymentSchema = FeatureDefinitions.schema(List.of(payment));
            var paymentRegistry = new FeatureRegistry(paymentSchema, services, "com.tencent.mm", errors::add);
            var installations = new AtomicInteger();
            paymentRegistry.register(payment, context -> installations.incrementAndGet());
            var paymentValues = new TreeMap<>(paymentSchema.defaults());
            paymentValues.putAll(AutoRedPacketSettings.patch(paymentValues, Map.of("hb_auto_enable", true)));
            paymentRegistry.apply(paymentValues, 3180);
            paymentValues.putAll(AutoRedPacketSettings.patch(paymentValues, Map.of("hb_stats_count", 8)));
            paymentRegistry.apply(paymentValues, 3180);
            check(installations.get() == 1);
            paymentValues.putAll(AutoRedPacketSettings.patch(paymentValues, Map.of("hb_skip_self", true)));
            paymentRegistry.apply(paymentValues, 3180);
            check(installations.get() == 2);
            paymentRegistry.invalidate(AutoRedPacketSettings.ID);
            paymentRegistry.apply(paymentValues, 3180);
            check(installations.get() == 3);
            check(paymentRegistry.states().get(AutoRedPacketSettings.ID).equals("ENABLED"));
            paymentRegistry.apply(paymentValues, 3180);
            check(installations.get() == 3);
            paymentRegistry.close();
            check(paymentRegistry.states().get(AutoRedPacketSettings.ID).equals("DISABLED"));

        }
        // The real deferred cache API keeps weight reserved through failed/asynchronous cleanup.
        try (Services services = new Services()) {
            List<Throwable> failures = new ArrayList<>();
            FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", failures::add);
            boolean[] drained = {false};
            registry.register(definition, context -> {
                DeferredCleanup owner = new DeferredCleanup() {
                    public void close() { }
                    public boolean cleanupComplete() { return drained[0]; }
                };
                context.own(owner);
                context.<String, String>cache(owner).put("retained", "state", 16);
            });
            registry.apply(on, 3180);
            check(services.bytes.used() == 16);
            registry.close();
            check(services.bytes.used() == 16 && services.handles.used() == 1);
            registry.apply(on, 3180);
            check(services.bytes.used() == 16);
            drained[0] = true;
            registry.close(); registry.close();
            check(services.bytes.used() == 0 && services.handles.used() == 0);
        }
        exitNotificationSurvivesClose();
        System.out.println("PASS: unified definition/context, config restart, generation isolation, owned resources, rollback, backup restore");
    }
}
