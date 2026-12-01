package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Admission and lifecycle invariants, including independent capacity for 128 registered features. */
@SuppressWarnings("try")
public final class FeatureFoundationChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    @FunctionalInterface private interface Work { void run() throws Exception; }
    private static void rejects(Work work) throws Exception {
        try { work.run(); throw new AssertionError("Expected refusal"); }
        catch (IllegalArgumentException | RejectedExecutionException expected) { }
    }
    private static FeatureDefinition definition(String id, FeatureBudget budget) {
        var key = new SettingKey<>(id + ".enabled", id, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
        return new FeatureDefinition(id, id, "test", id, key, List.of(key), Set.of("com.tencent.mm"), Set.of(3180L), 8, budget);
    }
    private static void partitions() throws Exception {
        var budget = new FeatureBudget(1, 4, 2, 1, 1, 2, 8, 1, 1, 0);
        var definitions = new ArrayList<FeatureDefinition>();
        for (int i = 0; i < 128; i++) definitions.add(definition("feature_" + i, budget));
        var plan = new FeatureResourcePlan(definitions);
        check(plan.features() == 128 && plan.total(FeatureBudget::modifyingTargets) == 128);
        var handles = new ResourceBudget(plan.handlePartitions());
        var held = new ArrayList<AutoCloseable>();
        for (var feature : definitions) {
            held.add(handles.reserve(feature.id(), 4));
            rejects(() -> handles.reserve(feature.id(), 1));
        }
        rejects(() -> handles.reserve("unregistered", 1));
        check(handles.used() == 512);
        for (var lease : held) { lease.close(); lease.close(); }
        check(handles.used() == 0);
        rejects(() -> new FeatureResourcePlan(List.of(definitions.get(0), definitions.get(0))));
        rejects(() -> new FeatureResourcePlan(List.of(definition("missing", FeatureBudget.UNDECLARED))));
        var exactCache = new FeatureResourcePlan(List.of(definition("exact_cache",
                new FeatureBudget(0, 1, 0, 0, 0, 1, FeatureResourcePlan.MAX_CACHE_BYTES, 0, 0, 0))));
        check(exactCache.total(FeatureBudget::cacheBytes) == FeatureResourcePlan.MAX_CACHE_BYTES);
        rejects(() -> new FeatureResourcePlan(List.of(definition("too_large",
                new FeatureBudget(0, 1, 0, 0, 0, 1, FeatureResourcePlan.MAX_CACHE_BYTES + 1, 0, 0, 0)))));
        rejects(() -> new FeatureResourcePlan(List.of(definition("database_write_sharing", budget))).modifyingPartitions());
        // 128 real-style declarations with eight settings each exercise persistence above the old 256-key ceiling.
        var settings = new ArrayList<SettingKey<?>>();
        var config = new HashMap<String, Object>();
        for (int feature = 0; feature < 128; feature++) for (int field = 0; field < 8; field++) {
            String id = "feature_" + feature;
            var key = new SettingKey<>(id + ".setting_" + field, id, Integer.class, 0, 1, BackupPolicy.INCLUDE, value -> value >= 0);
            settings.add(key);config.put(key.id(), field);
        }
        var expandedSchema = new ConfigSchema(settings);
        check(ConfigCodec.decode(expandedSchema, ConfigCodec.encode(expandedSchema, config, true), true).equals(config));
        check(ConfigCodec.decode(expandedSchema, ConfigCodec.encode(expandedSchema, config, false), false).equals(config));
        var tooManySettings = new ArrayList<SettingKey<?>>();
        for (int i = 0; i <= ConfigSchema.MAX_SETTINGS; i++) tooManySettings.add(new SettingKey<>(
                "large.setting_" + i, "large", Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true));
        rejects(() -> new ConfigSchema(tooManySettings));
        var expanded = new ArrayList<>(definitions);
        for (int i = 128; i <= FeatureResourcePlan.MAX_FEATURES; i++) expanded.add(definition("feature_" + i, budget));
        rejects(() -> new FeatureResourcePlan(expanded));
        var entries = new ResourceBudget(Map.of("a", 2L, "b", 2L));
        var bytes = new ResourceBudget(Map.of("a", 8L, "b", 8L));
        try (var first = new BudgetCache<String, String>(bytes, entries, "a", 2);
             var second = new BudgetCache<String, String>(bytes, entries, "a", 2);
             var other = new BudgetCache<String, String>(bytes, entries, "b", 2)) {
            first.put("1", "v", 1); second.put("2", "v", 1);
            rejects(() -> second.put("3", "v", 1));
            other.put("other", "v", 8); check(other.size() == 1);
            first.close(); second.put("3", "v", 1);
            check(entries.used("a") == 2 && bytes.used("a") == 2);
        }
        check(entries.used() == 0 && bytes.used() == 0);
        var source = new FeatureContextChecks.Services();
        var schema = FeatureDefinitions.schema(definitions);
        try (var registry = new FeatureRegistry(schema, source, "com.tencent.mm", failure -> { throw new AssertionError(failure); })) {
            AtomicInteger installed = new AtomicInteger();
            definitions.forEach(feature -> registry.register(feature, context -> installed.incrementAndGet()));
            var registryConfig = new HashMap<String, Object>(schema.defaults());
            definitions.forEach(feature -> registryConfig.put(feature.enabled().id(), true));
            registry.apply(registryConfig, 3180);check(installed.get() == 128 && registry.states().values().stream().allMatch("ENABLED"::equals));
            registry.apply(registryConfig, 9999);check(installed.get() == 128 && registry.states().values().stream().allMatch("UNSUPPORTED"::equals));
            registry.apply(registryConfig, 3180);check(installed.get() == 256);
            registryConfig.put(definitions.get(0).enabled().id(), false);registry.apply(registryConfig, 3180);
            check(registry.states().get(definitions.get(0).id()).equals("DISABLED"));
        } finally { source.close(); }
    }
    private static void hookTransitions() throws Exception {
        var entered = new CountDownLatch(1);var release = new CountDownLatch(1);
        var nativeCount = new AtomicInteger();var failure = new AtomicReference<Throwable>();
        var hooks = new SharedHooks<String, String>(2, Map.of("a", 2L), (key, callback) -> {
            entered.countDown();
            if (!release.await(3, TimeUnit.SECONDS)) throw new AssertionError("Registry lock held during native installation");
            nativeCount.incrementAndGet();return nativeCount::decrementAndGet;
        }, failure::set);
        Thread installing = new Thread(() -> {
            try { hooks.subscribe("target", "a", event -> {}); }
            catch (RejectedExecutionException expected) { }
            catch (Throwable error) { failure.set(error); }
        });
        installing.start();check(entered.await(3, TimeUnit.SECONDS));
        rejects(() -> hooks.subscribe("target", "a", event -> {}));
        hooks.close();release.countDown();installing.join(3000);
        check(!installing.isAlive() && failure.get() == null && nativeCount.get() == 0 && hooks.pointCount() == 0 && hooks.subscriptionCount() == 0);
        var attempts = new AtomicInteger();
        var retry = new SharedHooks<String, String>(1, Map.of("a", 1L), (key, callback) -> () -> {
            if (attempts.incrementAndGet() == 1) throw new IllegalStateException();
        }, error -> {});
        var subscription = retry.subscribe("target", "a", event -> {});
        try { subscription.close(); throw new AssertionError(); } catch (IllegalStateException expected) { }
        check(retry.pointCount() == 1 && retry.subscriptionCount() == 1);
        rejects(() -> retry.subscribe("target", "a", event -> {}));
        retry.close();check(retry.pointCount() == 0 && retry.subscriptionCount() == 0);
    }
    private static void capabilityCloseRace() throws Exception {
        var domains = new com.nice.mm.core.host.HostCapabilities(1, 1);
        var key = new com.nice.mm.core.host.CapabilityKey<>("late_retry", AutoCloseable.class);
        var entered = new CountDownLatch(1);var proceed = new CountDownLatch(1);
        var attempts = new AtomicInteger();var failure = new AtomicReference<Throwable>();
        domains.register(key, () -> {
            entered.countDown();
            if (!proceed.await(3, TimeUnit.SECONDS)) throw new AssertionError("Factory did not finish");
            return () -> { if (attempts.incrementAndGet() == 1) throw new IllegalStateException(); };
        });
        Thread opening = new Thread(() -> {
            try { domains.acquire(key);failure.set(new AssertionError("Closed domain escaped")); }
            catch (IllegalStateException expected) { }
            catch (Throwable error) { failure.set(error); }
        });
        opening.start();check(entered.await(3, TimeUnit.SECONDS));domains.close();proceed.countDown();opening.join(3000);
        check(!opening.isAlive() && failure.get() == null && attempts.get() == 1);
        var charged = com.nice.mm.core.host.HostCapabilities.class.getDeclaredField("leases");charged.setAccessible(true);
        check(charged.getInt(domains) == 1);
        domains.close();domains.close();check(attempts.get() == 2 && charged.getInt(domains) == 0);
    }
    public static void main(String[] args) throws Exception {
        partitions();hookTransitions();capabilityCloseRace();
        var domains = new com.nice.mm.core.host.HostCapabilities(1, 1);
        var closeAttempts = new AtomicInteger();
        var key = new com.nice.mm.core.host.CapabilityKey<>("retry", AutoCloseable.class);
        domains.register(key, () -> () -> { if (closeAttempts.incrementAndGet() == 1) throw new IllegalStateException(); });
        var lease = domains.acquire(key);
        try { lease.close();throw new AssertionError(); } catch (IllegalStateException expected) { }
        rejects(() -> domains.acquire(key));lease.close();lease.close();
        check(closeAttempts.get() == 2);domains.acquire(key).close();domains.close();
        System.out.println("PASS 128 feature declarations/registry generations and independent partitions; undeclared/duplicate/envelope refusal; 1024-setting persistence/backup round-trips; cross-cache entry quotas; capability final/orphan cleanup retry; unsupported state; lock-free native install/close race and failed unhook retry. No native Hook/performance acceptance");
    }
}
