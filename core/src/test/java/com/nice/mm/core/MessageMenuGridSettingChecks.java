package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.config.SettingKey;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import java.io.IOException;
import java.lang.reflect.Executable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/** Real schema, codec, resource admission and registry lifecycle; no Android or host bodies. */
public final class MessageMenuGridSettingChecks {
    private static int assertions;
    private MessageMenuGridSettingChecks() { }
    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }
    @FunctionalInterface private interface Action { void run() throws Exception; }
    private static void reject(Action action, String message) throws Exception {
        try { action.run(); }
        catch (IllegalArgumentException | IllegalStateException | RejectedExecutionException expected) {
            assertions++; return;
        }
        throw new AssertionError(message);
    }
    private static FeatureDefinition definition() {
        return FeatureDefinitions.all().stream().filter(d -> d.id().equals(MessageMenuGridSettings.ID))
                .findFirst().orElseThrow(() -> new AssertionError("Register the real message-menu-grid definition"));
    }
    private static Map<String,Object> configuration(ConfigSchema schema, boolean enabled, int columns, int rows) {
        var values = new HashMap<String,Object>(schema.defaults());
        values.put(MessageMenuGridSettings.ENABLED.id(), enabled);
        values.put(MessageMenuGridSettings.COLUMNS.id(), columns);
        values.put(MessageMenuGridSettings.MAX_ROWS.id(), rows);
        return values;
    }
    private static void settings(FeatureDefinition definition) throws Exception {
        ConfigSchema schema = ConfigSchema.standard();
        check(definition.title().equals("消息菜单扩展") && definition.route().equals("message-menu-grid"), "Name and real route");
        check(definition.activationSwitches().equals(List.of(MessageMenuGridSettings.ENABLED)), "One source master switch");
        check(definition.settings().equals(MessageMenuGridSettings.ALL_SETTINGS) && definition.settings().size() == 3,
                "Exactly enable, columns and maximum visible rows");
        for (var key : MessageMenuGridSettings.ALL_SETTINGS) {
            check(key.backupPolicy() == BackupPolicy.INCLUDE && key.featureId().equals(MessageMenuGridSettings.ID),
                    "Every field belongs to this feature and enters backup");
        }
        check(!MessageMenuGridSettings.ENABLED.defaultValue() && MessageMenuGridSettings.COLUMNS.defaultValue() == 5
                && MessageMenuGridSettings.MAX_ROWS.defaultValue() == 3, "Source defaults off / five columns / three rows");
        check(FeatureCatalog.search("消息菜单扩展").stream().anyMatch(e -> e.id().equals(definition.id())
                && e.route().equals(definition.route())), "Search reaches real feature");
        for (boolean enabled : new boolean[]{false, true}) for (int columns = 5; columns <= 8; columns++)
            for (int rows = 3; rows <= 5; rows++) {
                var values = configuration(schema, enabled, columns, rows);
                check(definition.enabledIn(values) == enabled, "Numeric settings never activate the feature");
                check(FeatureCatalog.enabled(schema, values).stream().filter(e -> e.id().equals(definition.id())).count()
                        == (enabled ? 1 : 0), "One catalog entry for every source configuration");
                for (boolean backup : new boolean[]{false, true}) {
                    var decoded = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup);
                    for (var key : MessageMenuGridSettings.ALL_SETTINGS)
                        check(values.get(key.id()).equals(decoded.get(key.id())), "All 24 states survive local/backup round trips");
                }
            }
        for (var key : List.of(MessageMenuGridSettings.COLUMNS, MessageMenuGridSettings.MAX_ROWS)) {
            int min = key == MessageMenuGridSettings.COLUMNS ? 5 : 3;
            int max = key == MessageMenuGridSettings.COLUMNS ? 8 : 5;
            for (Object invalid : List.of(min - 1, max + 1, Integer.MIN_VALUE, Integer.MAX_VALUE, "5", true)) {
                check(!key.accepts(invalid), "Out of range and wrong types reject before persistence");
                reject(() -> schema.validate(Map.of(key.id(), invalid)), "Schema accepted invalid menu geometry");
            }
            check(!key.accepts(null), "Null numeric setting rejected");
        }
        for (boolean backup : new boolean[]{false, true}) {
            ConfigSchema old = new ConfigSchema(schema.keys().stream()
                    .filter(key -> !key.featureId().equals(definition.id())).toList());
            var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(old, Map.of(), backup), backup);
            for (var key : MessageMenuGridSettings.ALL_SETTINGS)
                check(migrated.get(key.id()).equals(key.defaultValue()), "Older Nice backups default this feature off");
            for (var missing : MessageMenuGridSettings.ALL_SETTINGS) {
                ConfigSchema partial = new ConfigSchema(schema.keys().stream().filter(key -> key != missing).toList());
                var input = configuration(schema, true, 8, 5); input.remove(missing.id());
                var decoded = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(partial, input, backup), backup);
                for (var key : MessageMenuGridSettings.ALL_SETTINGS)
                    check(decoded.get(key.id()).equals(key == missing ? key.defaultValue() : input.get(key.id())),
                            "Missing fields default without erasing the other stored options");
            }
            byte[] damaged = ConfigCodec.encode(schema, configuration(schema, true, 7, 4), backup);
            damaged[damaged.length - 1] ^= 1;
            try { ConfigCodec.decodeCurrentOrLegacy(damaged, backup); throw new AssertionError("Corrupt import accepted"); }
            catch (IOException expected) { assertions++; }
            SettingKey<Integer> unchecked = new SettingKey<>(MessageMenuGridSettings.COLUMNS.id(), definition.id(),
                    Integer.class, 9, 1, BackupPolicy.INCLUDE, value -> true);
            byte[] invalid = ConfigCodec.encode(new ConfigSchema(List.of(unchecked)), Map.of(), backup);
            try { ConfigCodec.decodeCurrentOrLegacy(invalid, backup); throw new AssertionError("Invalid stored columns accepted"); }
            catch (IOException expected) { assertions++; }
        }
    }
    private static void budget(FeatureDefinition definition) throws Exception {
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        FeatureBudget budget = plan.budget(definition.id());
        check(budget.equals(new FeatureBudget(3, 5, 1, 0, 1, 4, 256L * 1024, 0, 0, 0)),
                "Three exclusive targets, four subscriptions plus one owner handle, one cleanup slot and four 64 KiB frames");
        check(definition.resourceLimit() == 8 && plan.modifyingPartitions().get(definition.id()) == 3
                && plan.modifyingPartitions().get("forward_menu_sharing") == 11,
                "Six session resources fit the bounded session; shared partition includes the three reviewed multi-voice targets");
        check(plan.total(FeatureBudget::cacheBytes) <= FeatureResourcePlan.MAX_CACHE_BYTES, "Global admission ceiling respected");
        // Fill each actual declaration, then prove one additional item cannot borrow a peer's partition.
        for (var partitions : List.of(plan.handlePartitions(), plan.partitions(FeatureBudget::ownedHandles),
                plan.partitions(FeatureBudget::cacheEntries), plan.partitions(FeatureBudget::cacheBytes),
                plan.partitions(FeatureBudget::modifyingTargets), plan.partitions(FeatureBudget::taskSlots),
                plan.partitions(FeatureBudget::observations), plan.partitions(FeatureBudget::afterTargets),
                plan.partitions(FeatureBudget::scopedTargets), plan.partitions(FeatureBudget::capabilityLeases))) {
            var quotas = new ResourceBudget(partitions);
            long limit = partitions.get(definition.id());
            if (limit == 0) {
                reject(() -> quotas.reserve(definition.id(), 1), "Zero declaration accepted a reservation");
                check(quotas.used() == 0, "Zero declaration stays unallocated");
                continue;
            }
            AutoCloseable permit = quotas.reserve(definition.id(), limit);
            check(quotas.used() == limit, "Exactly at the declared boundary is admitted");
            reject(() -> quotas.reserve(definition.id(), 1), "Over-limit reservation accepted");
            check(quotas.used() == limit, "Rejected reservation cannot alter accounting");
            permit.close(); check(quotas.used() == 0, "Boundary permit returned");
        }
        System.out.println("PLAN features=" + plan.features() + ", exclusiveModifying=" + plan.total(FeatureBudget::modifyingTargets)
                + ", handles=" + plan.total(FeatureBudget::handles) + ", owned=" + plan.total(FeatureBudget::ownedHandles)
                + ", tasks=" + plan.total(FeatureBudget::taskSlots) + ", cacheEntries=" + plan.total(FeatureBudget::cacheEntries)
                + ", cacheBytes=" + plan.total(FeatureBudget::cacheBytes) + "/" + FeatureResourcePlan.MAX_CACHE_BYTES
                + ", after=" + plan.total(FeatureBudget::afterTargets) + ", leases=" + plan.total(FeatureBudget::capabilityLeases)
                + ", sessionObjects=" + FeatureDefinitions.all().stream().mapToInt(FeatureDefinition::resourceLimit).sum()
                + "; declarations, not measured RAM");
    }
    private static final class Owner implements DeferredCleanup {
        boolean ready = true, closed;
        int closes;
        @Override public void close() { closes++; closed = ready; }
        @Override public boolean cleanupComplete() { return closed; }
    }
    private static final class Services implements FeatureResources {
        final ResourceBudget handles, owned;
        final List<Throwable> errors = new ArrayList<>();
        final Map<Executable,FeatureInterceptor> hooks = new HashMap<>();
        final List<FeatureInterceptor> retired = new ArrayList<>();
        boolean failInstall, failUnhook;
        Services(FeatureDefinition definition) {
            handles = new ResourceBudget(Map.of(definition.id(), (long) definition.budget().handles()));
            owned = new ResourceBudget(Map.of(definition.id(), (long) definition.budget().ownedHandles()));
        }
        @Override public TaskOwner tasks(String id, Consumer<Throwable> errors) { throw new AssertionError("No fixture worker"); }
        @Override public <K,V> BudgetCache<K,V> cache(String id) { throw new AssertionError("No fixture cache"); }
        @Override public AutoCloseable observe(Executable method, String id, Consumer<Executable> callback) {
            throw new AssertionError("No fixture observer");
        }
        @SuppressWarnings("try")
        @Override public AutoCloseable own(String id, AutoCloseable resource) throws Exception {
            AutoCloseable ownPermit;
            try { ownPermit = owned.reserve(id, 1); }
            catch (RuntimeException rejected) { resource.close(); throw rejected; }
            AutoCloseable handlePermit;
            try { handlePermit = handles.reserve(id, 1); }
            catch (RuntimeException rejected) { ownPermit.close(); resource.close(); throw rejected; }
            return new DeferredCleanup() {
                boolean complete;
                @Override public void close() throws Exception {
                    if (complete) return;
                    resource.close();
                    if (resource instanceof DeferredCleanup deferred && !deferred.cleanupComplete()) return;
                    handlePermit.close(); ownPermit.close(); complete = true;
                }
                @Override public boolean cleanupComplete() { return complete; }
            };
        }
        @Override public AutoCloseable modify(Executable method, String id, FeatureInterceptor callback) {
            if (failInstall) throw new IllegalStateException("Fixture installation rejected");
            AutoCloseable permit = handles.reserve(id, 1);
            if (hooks.putIfAbsent(method, callback) != null) {
                try { permit.close(); } catch (Exception failure) { throw new AssertionError(failure); }
                throw new AssertionError("Duplicate fixture native target");
            }
            return () -> {
                if (failUnhook) throw new IllegalStateException("Fixture unhook failed");
                hooks.remove(method); retired.add(callback); permit.close();
            };
        }
        void zero() {
            check(handles.used() == 0 && owned.used() == 0 && hooks.isEmpty(), "All fixture resources returned");
        }
    }
    public static void nativeTarget() { }
    private static void lifecycle(FeatureDefinition definition) throws Exception {
        var schema = ConfigSchema.standard();
        var services = new Services(definition);
        var contexts = new ArrayList<FeatureContext>();
        var owners = new ArrayList<Owner>();
        var registry = new FeatureRegistry(schema, services, "com.tencent.mm", services.errors::add);
        Executable target = MessageMenuGridSettingChecks.class.getDeclaredMethod("nativeTarget");
        registry.register(definition, context -> {
            contexts.add(context); Owner owner = new Owner(); owners.add(owner);
            context.own(owner);
            context.modify(target, call -> call.proceed());
        });
        registry.apply(configuration(schema, false, 8, 5), 3180L);
        check(contexts.isEmpty(), "Disabled numeric configuration never installs");
        registry.apply(configuration(schema, true, 5, 3), 3180L);
        check(contexts.size() == 1 && services.hooks.size() == 1, "Enabled registry installs the declared owner");
        for (int columns = 5; columns <= 8; columns++) for (int rows = 3; rows <= 5; rows++)
            registry.apply(configuration(schema, true, columns, rows), 3180L);
        check(contexts.size() == 1 && contexts.get(0).isActive(), "Next-menu numeric updates retain the source owner generation");
        var lateCalls = new int[1]; Runnable late = contexts.get(0).guard(() -> lateCalls[0]++);
        owners.get(0).ready = false;
        services.failUnhook = true;
        registry.close();
        check(!contexts.get(0).isActive() && services.handles.used() == 2 && services.owned.used() == 1,
                "Pending owner and failed physical unhook remain charged");
        late.run(); check(lateCalls[0] == 0, "Closed generation rejects a late guarded callback");
        int installs = contexts.size();
        registry.apply(configuration(schema, true, 8, 5), 3180L);
        check(contexts.size() == installs && registry.states().get(definition.id()).equals("FAILED"),
                "Unfinished cleanup cannot be bypassed by opening a new generation");
        services.failUnhook = false; owners.get(0).ready = true;
        registry.close(); services.zero();
        for (int round = 0; round < 20; round++) {
            registry.apply(configuration(schema, true, 5 + round % 4, 3 + round % 3), 3180L);
            check(contexts.get(contexts.size() - 1).isActive(), "Repeated generation admitted");
            registry.close(); services.zero();
        }
        services.failInstall = true;
        registry.apply(configuration(schema, true, 8, 5), 3180L);
        check(registry.states().get(definition.id()).equals("FAILED"), "Partial install failure reports FAILED");
        services.zero();
        services.failInstall = false;
        registry.apply(configuration(schema, true, 8, 5), 3180L);
        check(registry.states().get(definition.id()).equals("ENABLED"), "Clean rollback permits a fresh owner");
        registry.close(); services.zero();
        int count = contexts.size();
        registry.apply(configuration(schema, true, 5, 3), 3179L);
        check(contexts.size() == count && registry.states().get(definition.id()).equals("UNSUPPORTED"), "Other host version not installed");
        var secondary = new FeatureRegistry(schema, services, "com.tencent.mm:tools", services.errors::add);
        secondary.register(definition, context -> { throw new AssertionError("Wrong process installer"); });
        secondary.apply(configuration(schema, true, 5, 3), 3180L);
        check(secondary.states().get(definition.id()).equals("UNSUPPORTED"), "Secondary process not installed");
        secondary.close();
    }
    public static void main(String[] args) throws Exception {
        FeatureDefinition definition = definition();
        settings(definition); budget(definition); lifecycle(definition);
        System.out.println("PASS message-menu-grid core: " + assertions + " assertions; 24 settings states, local/backup migration, real declaration quotas, pending cleanup, rollback, late callbacks and 20 generations; no native/UI acceptance");
    }
}
