package com.nice.mm.runtime;

import android.os.Looper;
import android.os.ManualMainQueue;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureDefinition;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureEnvironment;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.host.CapabilityKey;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.core.lifecycle.SharedTasks;
import com.nice.mm.core.lifecycle.TaskOwner;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** Real runtime/registry assembly. A scenario supplies actual production installers after they stabilize. */
public final class RealTailInstallationHarness implements AutoCloseable {
    public static final HostProfile PROFILE = Boolean.getBoolean("nice.realtail.modern")
            ? HostProfile.V8080_3220 : HostProfile.V8078_3180;
    public static final FeatureEnvironment HOST = reviewedProfile();
    private static FeatureEnvironment reviewedProfile() {
        var manifest = HostCapabilityManifest.environment(PROFILE);
        if (PROFILE == HostProfile.V8080_3220 && manifest.supports(HostCapability.LEGACY_CONTRACTS))
            throw new AssertionError("Legacy admission on 3220");
        if (!Boolean.getBoolean("nice.realtail.candidate")) return manifest;
        var capabilities = new java.util.HashSet<>(manifest.capabilities());
        if (PROFILE != HostProfile.V8080_3220 || !capabilities.add(HostCapability.REAL_NAME_TAIL))
            throw new AssertionError("Candidate requires an unpublished 3220 tail contract");
        return new FeatureEnvironment(PROFILE, capabilities);
    }
    public final Api102Driver nativeApi = new Api102Driver();
    public final List<Throwable> errors = new CopyOnWriteArrayList<>();
    public final AtomicInteger recoveryRequests = new AtomicInteger();
    public final RuntimeServices services;
    public final FeatureRegistry registry;
    public final ConfigSchema schema;
    private final Map<String, FeatureDefinition> definitions = new LinkedHashMap<>();
    private Map<String, Object> values;

    public RealTailInstallationHarness(String... featureIds) {
        ManualMainQueue.reset();
        Set<String> requested = Set.copyOf(Arrays.asList(featureIds));
        for (FeatureDefinition definition : FeatureDefinitions.all()) {
            if (requested.contains(definition.id())) definitions.put(definition.id(), definition);
        }
        if (definitions.size() != requested.size()) throw new IllegalArgumentException("Unknown fixture feature");
        schema = FeatureDefinitions.schema(definitions.values());
        values = schema.defaults();
        services = new RuntimeServices(nativeApi.api(), errors::add);
        services.setRecovery(recoveryRequests::incrementAndGet);
        registry = FeatureRegistry.withFeatureErrors(schema, services, "com.tencent.mm",
                (feature, failure) -> errors.add(failure));
    }
    /** Full production registration, then the four real owners exercised by this fixture. */
    public RealTailInstallationHarness(android.app.Application application) {
        this(FeatureDefinitions.all().stream().map(FeatureDefinition::id).toArray(String[]::new));
        RuntimeFeatures.register(registry, application);
        // Unrelated always-installed toolbar and default-on shortcut need different Android
        // boundaries. Select only this suite's owners before any lifecycle starts; never
        // replace a definition, installer, resource service, configuration default or error.
        Set<String> exercised = Set.of(
                com.nice.mm.core.feature.GroupRealNameTailSettings.ID,
                com.nice.mm.core.feature.MemberTitleSettings.ID,
                com.nice.mm.core.feature.ProfileExtensionSettings.ID,
                com.nice.mm.core.feature.GroupNicknameWidthSettings.ID);
        try {
            for (String name : List.of("definitions", "installers", "controllers")) {
                Map<?, ?> registered = (Map<?, ?>) field(registry, FeatureRegistry.class, name);
                if (!registered.keySet().containsAll(exercised)) throw new IllegalStateException("Missing actual chat-name registration");
                registered.keySet().retainAll(exercised);
            }
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Unable to select installation fixture scope", failure);
        }
    }
    public void register(String feature, FeatureRegistry.Installer actualInstaller) {
        FeatureDefinition definition = definitions.get(feature);
        if (definition == null) throw new IllegalArgumentException("Feature outside fixture schema");
        registry.register(definition, actualInstaller);
    }
    /** Factory injection keeps the real HostCapabilities registry, lease and owned-handle accounting. */
    public <T extends AutoCloseable> void registerCapability(CapabilityKey<T> key, HostCapabilities.Factory<T> factory)
            throws ReflectiveOperationException {
        ((HostCapabilities) field(services, RuntimeServices.class, "capabilities")).register(key, factory);
    }
    public void apply(Map<String, ?> patch) throws Exception { apply(patch, HOST); }
    public void apply(Map<String, ?> patch, FeatureEnvironment environment) throws Exception {
        Map<String, Object> next = new LinkedHashMap<>(values);
        next.putAll(patch);
        values = schema.validate(next);
        Looper.worker(() -> registry.apply(values, environment));
    }
    public Map<String, Object> configuration() { return Map.copyOf(values); }
    public void closeRegistryOnce() throws Exception { Looper.worker(registry::close); }
    public Map<String, Long> runtimeUsage(String owner) throws ReflectiveOperationException {
        Map<String, Long> result = new LinkedHashMap<>();
        for (String name : List.of("handles", "ownedHandles", "cacheBytes", "cacheEntries", "observations",
                "afterSubscriptions", "capabilityLeases", "scopedSubscriptions")) {
            result.put(name, budget(services, RuntimeServices.class, name).used(owner));
        }
        return Map.copyOf(result);
    }
    /** Physical targets and feature subscriptions are observed independently of handle budgets. */
    public Map<java.lang.reflect.Executable, List<String>> sharedSubscriptions(String runtimeField)
            throws ReflectiveOperationException {
        if (!Set.of("chatNameBindings", "beforeTransferQueries").contains(runtimeField))
            throw new IllegalArgumentException("Only the two reviewed integration chains");
        Object adapter = field(services, RuntimeServices.class, runtimeField);
        Object chain = field(adapter, adapter.getClass(), "chain");
        @SuppressWarnings("unchecked") Map<java.lang.reflect.Executable, ?> targets =
                (Map<java.lang.reflect.Executable, ?>) field(chain, chain.getClass(), "targets");
        Map<java.lang.reflect.Executable, List<String>> result = new LinkedHashMap<>();
        synchronized (targets) {
            for (var entry : targets.entrySet()) {
                Object[] callbacks = (Object[]) field(entry.getValue(), entry.getValue().getClass(), "callbacks");
                java.util.ArrayList<String> owners = new java.util.ArrayList<>();
                for (Object callback : callbacks) {
                    if (Boolean.TRUE.equals(field(callback, callback.getClass(), "active")))
                        owners.add((String) field(callback, callback.getClass(), "feature"));
                }
                result.put(entry.getKey(), List.copyOf(owners));
            }
        }
        return Map.copyOf(result);
    }
    /** Observe a genuinely session-owned helper; this never constructs or registers business objects. */
    public Object ownedResource(String feature, Class<?> expected) throws ReflectiveOperationException {
        @SuppressWarnings("unchecked") Map<String, ?> controllers = (Map<String, ?>)
                field(registry, FeatureRegistry.class, "controllers");
        Object controller = controllers.get(feature);
        Object scope = field(controller, controller.getClass(), "scope");
        if (scope == null) throw new AssertionError("No active resource scope for " + feature);
        Iterable<?> resources = (Iterable<?>) field(scope, scope.getClass(), "resources");
        Object found = null;
        synchronized (scope) {
            for (Object resource : resources) {
                Object candidate = unwrapOwned(resource, expected, 0);
                if (candidate != null) {
                    if (found != null) throw new AssertionError("Ambiguous owned helper " + expected.getName());
                    found = candidate;
                }
            }
        }
        if (found == null) throw new AssertionError("Missing genuinely owned helper " + expected.getName());
        return found;
    }
    private static Object unwrapOwned(Object value, Class<?> expected, int depth) throws ReflectiveOperationException {
        if (expected.isInstance(value)) return value;
        if (value == null || depth >= 3) return null;
        for (Field candidate : value.getClass().getDeclaredFields()) {
            if (!candidate.getName().equals("handle") && !candidate.getName().equals("val$handle")) continue;
            candidate.setAccessible(true);
            Object result = unwrapOwned(candidate.get(value), expected, depth + 1);
            if (result != null) return result;
        }
        return null;
    }
    /** This probes RuntimeServices' worker pool; a production owner's separate pool is probed explicitly. */
    public int runtimeTasks(String feature) throws ReflectiveOperationException {
        return tasks((SharedTasks) field(services, RuntimeServices.class, "tasks"), feature);
    }
    public void assertRuntimeReleased(String feature) throws ReflectiveOperationException {
        Map<String, Long> usage = runtimeUsage(feature);
        if (usage.values().stream().anyMatch(value -> value != 0L) || runtimeTasks(feature) != 0)
            throw new AssertionError("Runtime still owns " + feature + ": " + usage + ", tasks=" + runtimeTasks(feature));
    }
    /** Read real static or instance ledgers, including a service's own main/cleanup/worker budgets. */
    public static ResourceBudget budget(Object owner, Class<?> type, String name) throws ReflectiveOperationException {
        return (ResourceBudget) field(owner, type, name);
    }
    public static int tasks(SharedTasks pool, String feature) throws ReflectiveOperationException {
        synchronized (pool) {
            @SuppressWarnings("unchecked") Map<String, TaskOwner> owners = (Map<String, TaskOwner>) field(pool, SharedTasks.class, "owners");
            TaskOwner owner = owners.get(feature);
            return owner == null ? 0 : owner.size();
        }
    }
    public static Object field(Object owner, Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
    /** Scenarios release blocked work and explicitly assert debt before this final disposal. */
    @Override public void close() throws Exception {
        try {
            closeRegistryOnce();
            ManualMainQueue.runReady();
            closeRegistryOnce();
        } finally { services.close(); }
    }
}
