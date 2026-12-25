package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

/** Production schema/registry/locator checks; the DEX backend supplies explicit descriptors. */
public final class DisableHotUpdateChecks {
    private static int checks;
    private static void check(boolean value, String label) { checks++; if (!value) throw new AssertionError(label); }
    private interface Action { void run() throws Exception; }
    private static void reject(Action action) throws Exception {
        try { action.run(); throw new AssertionError("Invalid query/config accepted"); }
        catch (IllegalArgumentException | IllegalStateException | NoSuchMethodException | RejectedExecutionException expected) { checks++; }
    }
    public static int candidate(String value) { return 1; }
    private static DexLocator locator(int capacity, AtomicInteger scans, boolean fail, List<String> found) {
        var identity = new HostIdentity("com.tencent.mm", "com.tencent.mm", 3180, 1,
                DisableHotUpdateChecks.class.getClassLoader(), List.of(new HostIdentity.Source("base.apk", 1, 1)));
        return new DexLocator(identity, source -> new DexLocator.Backend() {
            public List<String> methods(DexQuery query) {
                scans.incrementAndGet(); if (fail) throw new IllegalStateException("scan sentinel"); return found;
            }
            public void close() { }
        }, () -> { }, capacity);
    }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(DisableHotUpdateSettings.ID)).findFirst().orElseThrow();
        check(definition.category() == FeatureCategory.ADVANCED && definition.route().equals("disable-hot-update"), "Catalog/route");
        check(!definition.enabledIn(schema.defaults()) && definition.settings().equals(DisableHotUpdateSettings.ALL_SETTINGS), "Independent default off");
        check(definition.budget().modifyingTargets() == 4 && definition.budget().handles() == 5
                && definition.budget().ownedHandles() == 1 && definition.budget().capabilityLeases() == 1
                && definition.budget().cacheBytes() == 0 && definition.budget().taskSlots() == 0, "Bounded hook/lease-only budget");
        for (String process : List.of("com.tencent.mm", "com.tencent.mm:push", "com.tencent.mm:tools", "com.tencent.mm:appbrand0"))
            check(definition.supportsProcess(process), "Host process family");
        for (String process : List.of("com.tencent.mm:", "com.tencent.mmx:push", "other:push", "com.tencent.mm.extra"))
            check(!definition.supportsProcess(process), "Foreign/empty process rejected");
        check(!DisableHotUpdateSettings.childProcess(null) && !DisableHotUpdateSettings.childProcess("com.tencent.mm"), "Child entry boundary");
        var dpi = FeatureDefinitions.all().stream().filter(d -> d.id().equals(DpiSettings.ID)).findFirst().orElseThrow();
        check(!dpi.supportsProcess("com.tencent.mm:push") && dpi.supportsProcess("com.tencent.mm:tools"), "Exact existing declarations unchanged");
        for (boolean backup : new boolean[]{false, true}) for (boolean enabled : new boolean[]{false, true}) {
            var values = new TreeMap<String, Object>(schema.defaults()); values.put(DisableHotUpdateSettings.ENABLED.id(), enabled);
            values.put(ConfigSchema.LOGGING_ENABLED.id(), true);
            var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup);
            check(restored.get(DisableHotUpdateSettings.ENABLED.id()).equals(enabled)
                    && Boolean.TRUE.equals(restored.get(ConfigSchema.LOGGING_ENABLED.id())), "Storage/backup round trip");
            check(FeatureCatalog.enabled(schema, restored).stream().anyMatch(e -> e.id().equals(definition.id())) == enabled, "Enabled catalog");
            var previous = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d -> !d.id().equals(definition.id())).toList());
            var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previous, previous.defaults(), backup), backup);
            check(Boolean.FALSE.equals(migrated.get(DisableHotUpdateSettings.ENABLED.id())), "Prior schema upgrades with default off");
        }
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        var withoutHotUpdate = new FeatureResourcePlan(FeatureDefinitions.all().stream()
                .filter(value -> !value.id().equals(DisableHotUpdateSettings.ID)).toList());
        check(plan.total(FeatureBudget::cacheBytes) == withoutHotUpdate.total(FeatureBudget::cacheBytes)
                && FeatureResourcePlan.MAX_CACHE_BYTES - plan.total(FeatureBudget::cacheBytes) == 8L * 1024,
                "Hot update adds no cache; reviewed directory headroom retained");
        var query = DexQuery.stringMethods("hot.test", 1, List.of("prefix", "suffix"));
        check(!query.exactAnchors() && query.anyParameters() && query.returns().equals("*"), "Source contains-string semantics");
        var method = DisableHotUpdateChecks.class.getMethod("candidate", String.class);
        check(MethodDescriptor.matches(method, query), "Wildcard result preserves source return filter");
        reject(() -> DexQuery.stringMethods("hot.weak", 1, List.of("single")));
        String descriptor = "Lcom/nice/mm/core/DisableHotUpdateChecks;->candidate(Ljava/lang/String;)I";
        AtomicInteger scans = new AtomicInteger();
        try (var locator = locator(2, scans, false, List.of(descriptor, descriptor))) {
            check(locator.findAll(query).equals(List.of(method)), "Descriptor dedup/resolution");
            check(locator.findAll(query).size() == 1 && scans.get() == 1, "Bounded cached query");
            reject(() -> locator.locateAll(query)); // Existing strict API never accepts substring multi-queries.
        }
        scans.set(0);
        var exact = DexQuery.exactMethods("hot.optional", 1, List.of("a", "b"), "void");
        try (var locator = locator(1, scans, false, List.of())) {
            check(locator.findAll(exact).isEmpty() && locator.findAll(exact).isEmpty() && scans.get() == 1, "Optional absence negatively cached");
            reject(() -> locator.locateAll(exact));
            reject(() -> locator.findAll(query)); // An absent query still consumes its one cache slot.
        }
        scans.set(0);
        try (var locator = locator(2, scans, true, List.of())) {
            reject(() -> locator.findAll(query)); reject(() -> locator.findAll(query));
            check(scans.get() == 1, "Real scan errors never become optional success");
        }
        try (var locator = locator(32, scans, false, Collections.nCopies(17, descriptor))) {
            reject(() -> locator.findAll(query));
        }
        System.out.println("PASS hot-update schema/backup/upgrade/process-family/optional DEX/strict API/error/capacity: " + checks + " assertions; no ART acceptance");
        System.out.println("RESOURCE_TOTAL features=" + FeatureDefinitions.all().size() + " modifying=" + plan.total(FeatureBudget::modifyingTargets)
                + " handles=" + plan.total(FeatureBudget::handles) + " owned=" + plan.total(FeatureBudget::ownedHandles)
                + " capabilities=" + plan.total(FeatureBudget::capabilityLeases) + " tasks=" + plan.total(FeatureBudget::taskSlots)
                + " entries=" + plan.total(FeatureBudget::cacheEntries) + " cacheBytes=" + plan.total(FeatureBudget::cacheBytes));
    }
}
