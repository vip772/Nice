package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.SharedHooks;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

/** Real core implementation, no Android/ART or timing claim. Also runs against pre-change core. */
public final class BehaviorOptimizationChecks {
    private static int checks;
    private static void check(boolean ok) {
        checks++;
        if (!ok) throw new AssertionError("Check " + checks);
    }
    @FunctionalInterface private interface Action { void run() throws Exception; }
    private static void rejects(Class<? extends Throwable> type, Action action) {
        try { action.run(); }
        catch (Throwable failure) { check(type.isInstance(failure)); return; }
        throw new AssertionError("Expected " + type.getName());
    }
    private static void close(AutoCloseable value) {
        try { value.close(); } catch (Exception failure) { throw new AssertionError(failure); }
    }
    private static void config(String[] args) throws Exception {
        ConfigSchema schema = ConfigSchema.standard();
        Map<String,Object> defaults = schema.defaults();
        check(defaults.equals(schema.validate(Map.of())));
        check(defaults != schema.defaults());
        check(defaults.keySet().stream().toList().equals(new ArrayList<>(new TreeSet<>(defaults.keySet()))));
        rejects(UnsupportedOperationException.class, () -> defaults.clear());
        Map<String,Object> input = new LinkedHashMap<>(defaults);
        Map<String,Object> validated = schema.validate(input);
        input.clear();
        check(validated.equals(defaults));
        rejects(UnsupportedOperationException.class, () -> validated.clear());
        rejects(NullPointerException.class, () -> schema.validate(null));
        rejects(IllegalArgumentException.class, () -> schema.validate(Map.of("unknown", true)));
        rejects(IllegalArgumentException.class, () -> schema.validate(Map.of(ConfigSchema.LOGGING_ENABLED.id(), "true")));
        byte[] encoded = ConfigCodec.encode(schema, defaults, false);
        check(Arrays.equals(encoded, ConfigCodec.encode(schema, schema.validate(defaults), false)));
        check(defaults.equals(ConfigCodec.decode(schema, encoded, false)));
        if (args.length > 0) java.nio.file.Files.write(java.nio.file.Path.of(args[0]), encoded);
        System.out.println("CONFIG keys=" + schema.keys().size() + " encoded bytes=" + encoded.length);
        for (FeatureCatalog.Entry entry : FeatureCatalog.all()) {
            for (var enabled : entry.activationSwitches()) {
                var selected = new HashMap<>(defaults);
                selected.put(enabled.id(), true);
                check(FeatureCatalog.enabled(schema, selected).contains(entry));
            }
            var key = entry.enabled();
            if (key.defaultValue()) continue; // Canonical quick_settings identity is intentionally special.
            var clone = new SettingKey<>(key.id(), key.featureId(), key.type(), key.defaultValue(),
                    key.sinceVersion(), key.backupPolicy(), key.validator());
            var equalEntry = new FeatureCatalog.Entry(entry.id(), entry.title(), entry.keywords(), entry.route(), clone);
            check(FeatureCatalog.enabled(List.of(equalEntry), schema, defaults).size()
                    == (Boolean.TRUE.equals(defaults.get(key.id())) ? 1 : 0));
            var foreign = new SettingKey<>(key.id(), key.featureId(), key.type(), false,
                    key.sinceVersion() + 1, key.backupPolicy(), key.validator());
            var foreignEntry = new FeatureCatalog.Entry(entry.id(), entry.title(), entry.keywords(), entry.route(), foreign);
            rejects(IllegalArgumentException.class, () -> FeatureCatalog.enabled(List.of(foreignEntry), schema, defaults));
            rejects(IllegalArgumentException.class, () -> FeatureCatalog.enabled(List.of(entry, entry), schema, defaults));
        }
        var ids = new ArrayList<>(List.of("a", "a".repeat(80), "a".repeat(81), "A", "_a", "a-b", "a.b_0", "a\n", "é", "a中"));
        for (int i = 0; i < 256; i++) ids.add("a" + (char) i);
        for (String id : ids) {
            boolean expected = id.matches("[a-z][a-z0-9_.]{0,79}");
            var key = new SettingKey<>(id, "test", String.class, "", 1, BackupPolicy.INCLUDE, v -> true);
            try { new ConfigSchema(List.of(key)); check(expected); }
            catch (IllegalArgumentException failure) { check(!expected); }
        }
        // Pattern is shared, Matchers and mutable defaults must not be shared between threads.
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread[] threads = new Thread[4];
        for (int i = 0; i < threads.length; i++) {
            threads[i] = new Thread(() -> {
                try {
                    for (int n = 0; n < 20; n++)
                        if (!ConfigSchema.standard().validate(defaults).equals(defaults)) throw new AssertionError();
                } catch (Throwable error) { failure.compareAndSet(null, error); }
            });
            threads[i].start();
        }
        for (Thread thread : threads) thread.join(10_000);
        for (Thread thread : threads) check(!thread.isAlive());
        check(failure.get() == null);
    }
    private static final class Bus {
        Consumer<String> dispatch;
        int installs, removals;
        boolean failClose;
        AutoCloseable install(String key, Consumer<String> callback) {
            installs++; dispatch = callback;
            return () -> {
                if (failClose) throw new IllegalStateException("unhook");
                removals++;
            };
        }
    }
    private static void allOwners() throws Exception {
        Map<String,Long> partitions = new LinkedHashMap<>();
        for (var definition : FeatureDefinitions.all()) partitions.put(definition.id(), 1L);
        for (int cycle = 0; cycle < 20; cycle++) {
            Bus bus = new Bus();
            SharedHooks<String,String> hooks = new SharedHooks<>(1, partitions, bus::install, f -> { throw new AssertionError(f); });
            List<String> owners = new ArrayList<>(partitions.keySet());
            if (cycle % 2 == 1) Collections.reverse(owners);
            List<AutoCloseable> handles = new ArrayList<>();
            List<String> calls = new ArrayList<>();
            for (String owner : owners) handles.add(hooks.subscribe("target", owner, e -> calls.add(owner)));
            check(bus.installs == 1);
            bus.dispatch.accept("first");
            check(calls.equals(owners));
            rejects(RejectedExecutionException.class, () -> hooks.subscribe("target", owners.get(0), e -> {}));
            close(handles.remove(0));
            calls.clear(); bus.dispatch.accept("second");
            check(calls.equals(owners.subList(1, owners.size())));
            for (AutoCloseable handle : handles) close(handle);
            check(hooks.pointCount() == 0 && hooks.subscriptionCount() == 0 && bus.removals == 1);
            int count = calls.size(); bus.dispatch.accept("late"); check(calls.size() == count);
            hooks.close();
        }
    }
    private static void reentrant() throws Exception {
        Bus bus = new Bus();
        List<String> calls = new ArrayList<>();
        AtomicInteger errors = new AtomicInteger();
        SharedHooks<String,String> hooks = new SharedHooks<>(1, Map.of("a",1L,"b",1L,"c",1L,"f",1L), bus::install,
                failure -> { errors.incrementAndGet(); throw new IllegalStateException("report"); });
        AutoCloseable[] b = new AutoCloseable[1];
        hooks.subscribe("target", "a", event -> {
            calls.add("a:" + event);
            if (event.equals("outer")) {
                close(b[0]);
                try { hooks.subscribe("target", "c", e -> calls.add("c:" + e)); }
                catch (Exception failure) { throw new AssertionError(failure); }
                bus.dispatch.accept("inner");
            }
        });
        b[0] = hooks.subscribe("target", "b", event -> calls.add("b:" + event));
        hooks.subscribe("target", "f", event -> { throw new IllegalStateException("callback"); });
        bus.dispatch.accept("outer");
        check(calls.equals(List.of("a:outer", "a:inner", "c:inner")));
        check(errors.get() == 2);
        calls.clear(); bus.dispatch.accept("next");
        check(calls.equals(List.of("a:next", "c:next")));
        hooks.close(); check(hooks.pointCount() == 0 && hooks.subscriptionCount() == 0);
        System.out.println("REENTRANT " + calls + " errors=" + errors.get());
    }
    private static void concurrent() throws Exception {
        Bus bus = new Bus();
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch entered = new CountDownLatch(1), resume = new CountDownLatch(1);
        AtomicReference<Throwable> error = new AtomicReference<>();
        SharedHooks<String,String> hooks = new SharedHooks<>(1, Map.of("a",1L,"b",1L,"c",1L), bus::install, f -> error.set(f));
        hooks.subscribe("target", "a", e -> {
            calls.add("a"); entered.countDown();
            try { if (!resume.await(10, TimeUnit.SECONDS)) throw new AssertionError("timeout"); }
            catch (InterruptedException failure) { Thread.currentThread().interrupt(); throw new AssertionError(failure); }
        });
        AutoCloseable b = hooks.subscribe("target", "b", e -> calls.add("b"));
        Thread worker = new Thread(() -> bus.dispatch.accept("first")); worker.start();
        check(entered.await(10, TimeUnit.SECONDS));
        b.close(); hooks.subscribe("target", "c", e -> calls.add("c"));
        resume.countDown(); worker.join(10_000); check(!worker.isAlive());
        check(error.get() == null && calls.equals(List.of("a")));
        bus.dispatch.accept("next"); check(calls.equals(List.of("a", "a", "c")));
        hooks.close(); check(hooks.subscriptionCount() == 0);
    }
    private static void cleanupFailure() throws Exception {
        Bus bus = new Bus(); AtomicInteger calls = new AtomicInteger();
        SharedHooks<String,String> hooks = new SharedHooks<>(1, Map.of("a",1L), bus::install, f -> {});
        AutoCloseable handle = hooks.subscribe("target", "a", e -> calls.incrementAndGet());
        bus.failClose = true;
        rejects(IllegalStateException.class, handle::close);
        check(hooks.pointCount() == 1 && hooks.subscriptionCount() == 1);
        bus.dispatch.accept("late"); check(calls.get() == 0);
        rejects(RejectedExecutionException.class, () -> hooks.subscribe("target", "a", e -> {}));
        bus.failClose = false; handle.close(); handle.close();
        check(hooks.pointCount() == 0 && hooks.subscriptionCount() == 0 && bus.removals == 1);
        hooks.close();
    }
    public static void main(String[] args) throws Exception {
        config(args); allOwners(); reentrant(); concurrent(); cleanupFailure();
        System.out.println("PASS behavior equivalence: " + checks + " assertions; " + com.nice.mm.core.feature.FeatureDefinitions.all().size() + " real definition owners x20 cycles; JVM only");
    }
}
