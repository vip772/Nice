package com.nice.mm.core.feature;

import com.nice.mm.core.config.SettingKey;
import com.nice.mm.core.lifecycle.BudgetCache;
import com.nice.mm.core.lifecycle.TaskOwner;
import java.lang.reflect.Executable;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/** One enable generation. Acquisitions are owned before escaping to business code. */
public final class FeatureContext {
    private final FeatureDefinition definition;
    private final Map<String, Object> configuration;
    private final FeatureController.Session session;
    private final FeatureResources resources;
    private final Consumer<Throwable> errors;
    private final FeatureEnvironment environment;
    private final java.util.function.BooleanSupplier authorized;
    private TaskOwner tasks;

    FeatureContext(FeatureDefinition definition, Map<String, Object> configuration,
                   FeatureController.Session session, FeatureResources resources, Consumer<Throwable> errors) {
        this(definition, configuration, session, resources, errors, FeatureEnvironment.legacyCompatibility(), () -> true);
    }
    FeatureContext(FeatureDefinition definition, Map<String, Object> configuration,
                   FeatureController.Session session, FeatureResources resources, Consumer<Throwable> errors,
                   FeatureEnvironment environment) {
        this(definition, configuration, session, resources, errors, environment, () -> true);
    }
    FeatureContext(FeatureDefinition definition, Map<String, Object> configuration,
                   FeatureController.Session session, FeatureResources resources, Consumer<Throwable> errors,
                   FeatureEnvironment environment, java.util.function.BooleanSupplier authorized) {
        this.definition = definition;
        this.environment = Objects.requireNonNull(environment);
        this.authorized = Objects.requireNonNull(authorized);
        this.configuration = Map.copyOf(configuration);
        this.session = session;
        this.resources = resources;
        this.errors = errors;
    }
    public <T extends AutoCloseable> com.nice.mm.core.host.CapabilityLease<T> capability(
            com.nice.mm.core.host.CapabilityKey<T> key) throws Exception {
        requireActive();
        var lease = resources.capability(key, id());
        own(lease);
        return lease;
    }
    /** Retain a borrowed service and its quota until this generation's entered work has actually exited. */
    @SuppressWarnings("try")
    public <T extends AutoCloseable> com.nice.mm.core.host.CapabilityLease<T> capability(
            com.nice.mm.core.host.CapabilityKey<T> key, com.nice.mm.core.lifecycle.DeferredCleanup owner) throws Exception {
        Objects.requireNonNull(owner);
        requireActive();
        var lease = resources.capability(key, id());
        try {
            own(new com.nice.mm.core.lifecycle.DeferredCleanup() {
                private boolean complete;
                @Override public synchronized void close() throws Exception {
                    if (!complete && owner.cleanupComplete()) { lease.close(); complete = true; }
                }
                @Override public synchronized boolean cleanupComplete() { return complete; }
            });
        } catch (Exception | Error failure) {
            // The lease has not escaped to business code, so no work can yet depend on it.
            try { lease.close(); } catch (Exception cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
        return lease;
    }
    @FunctionalInterface public interface CapabilityWork<T, R> { R run(T capability) throws Exception; }

    /** Borrow on an entered worker for a single action; the capability must not escape the action. */
    @SuppressWarnings("try")
    public <T extends AutoCloseable, R> R withCapability(com.nice.mm.core.host.CapabilityKey<T> key,
            CapabilityWork<T, R> action) throws Exception {
        Objects.requireNonNull(action);
        requireActive();
        final class Borrow implements com.nice.mm.core.lifecycle.DeferredCleanup {
            com.nice.mm.core.host.CapabilityLease<T> lease;
            volatile boolean returned;
            private boolean complete;
            @Override public synchronized void close() throws Exception {
                if (!returned || complete) return; // Session shutdown cannot close a running reader.
                if (lease != null) {
                    lease.close();
                    if (lease instanceof com.nice.mm.core.lifecycle.DeferredCleanup deferred && !deferred.cleanupComplete()) return;
                    lease = null;
                }
                complete = true;
            }
            @Override public synchronized boolean cleanupComplete() { return complete; }
        }
        var borrow = new Borrow();
        try (var registration = session.lease(() -> resources.own(id(), borrow))) {
            try {
                requireActive();
                borrow.lease = resources.capability(key, id());
                requireActive();
                return action.run(borrow.lease.get());
            } finally { borrow.returned = true; }
        } finally {
            // If close raced with slot registration, let the session finish the empty slot.
            borrow.returned = true;
        }
    }

    public com.nice.mm.core.host.HostProfile hostProfile() { requireActive(); return environment.profile(); }
    public boolean supports(com.nice.mm.core.host.HostCapability capability) {
        requireActive();
        // Provisional contexts contain only the current installer's declared adapter contracts.
        return environment.canAttempt(capability);
    }
    public com.nice.mm.core.host.HostProfile requireHostCapability(com.nice.mm.core.host.HostCapability capability) {
        if (!supports(capability)) throw new UnsupportedOperationException("Required host capability unavailable: " + capability.id());
        return environment.profile();
    }
    public String moduleApkPath() { requireActive(); return resources.moduleApkPath(); }
    public String id() { return definition.id(); }
    public boolean isActive() { return session.isActive() && authorized.getAsBoolean(); }
    public <T> T setting(SettingKey<T> key) {
        if (!definition.settings().contains(key)) throw new IllegalArgumentException("Foreign setting");
        return key.type().cast(configuration.get(key.id()));
    }
    private void requireActive() {
        if (!isActive()) throw new RejectedExecutionException("Feature generation closed");
    }
    /** Guards late entry; already-running work must cooperate with cancellation. */
    public Runnable guard(Runnable callback) {
        Objects.requireNonNull(callback);
        return () -> { if (isActive()) callback.run(); };
    }
    public <E> Consumer<E> guard(Consumer<E> callback) {
        Objects.requireNonNull(callback);
        return event -> { if (isActive()) callback.accept(event); };
    }
    public Future<?> submit(Runnable work) {
        return submit(work, () -> { });
    }
    /** The after-exit signal is cleanup bookkeeping and intentionally remains callable after close. */
    public Future<?> submit(Runnable work, Runnable afterExit) {
        Objects.requireNonNull(work);
        Objects.requireNonNull(afterExit);
        TaskOwner owner;
        synchronized (this) {
            requireActive();
            if (tasks == null) {
                TaskOwner next = resources.tasks(id(), errors);
                session.own(next);
                tasks = next;
            }
            owner = tasks;
        }
        return owner.submit(guard(work), afterExit);
    }
    public <K, V> BudgetCache<K, V> cache() {
        requireActive();
        BudgetCache<K, V> cache = resources.cache(id());
        session.own(cache);
        return cache;
    }
    /** Keep cache reservations charged until the owning deferred cleanup has actually finished. */
    public <K, V> BudgetCache<K, V> cache(com.nice.mm.core.lifecycle.DeferredCleanup owner) {
        Objects.requireNonNull(owner);
        requireActive();
        BudgetCache<K, V> cache = resources.cache(id());
        session.own(new com.nice.mm.core.lifecycle.DeferredCleanup() {
            private boolean complete;
            @Override public synchronized void close() {
                if (!complete && owner.cleanupComplete()) { cache.close(); complete = true; }
            }
            @Override public synchronized boolean cleanupComplete() { return complete; }
        });
        return cache;
    }
    /** Observation after successful calls only; modifying hooks need a reviewed adapter. */
    public void observe(Executable method, Consumer<Executable> callback) throws Exception {
        requireActive();
        session.acquire(() -> resources.observe(method, id(), guard(callback)));
    }
    /** Guard installation and synchronous invocation against closed generations. */
    public void modify(Executable method, FeatureInterceptor callback) throws Exception {
        requireActive();
        session.acquire(() -> resources.modify(method, id(), call ->
                isActive() ? callback.invoke(call) : call.proceed()));
    }
    /**
     * Reviewed quote bridge tail: owned-session presentation suppression and native exit receipts
     * remain attached after invalidation. The callback must pass foreign objects/keys through and
     * must not start business work while inactive. Its physical hook stays charged until detached.
     */
    @SuppressWarnings("try")
    public AutoCloseable quoteXiaoweiCleanupModification(Executable method, FeatureInterceptor callback,
            java.util.function.BooleanSupplier detached) throws Exception {
        requireActive();
        if (!QuoteXiaoweiSettings.ID.equals(id())) throw new IllegalArgumentException("Wrong quote cleanup owner");
        Objects.requireNonNull(callback);
        Objects.requireNonNull(detached);
        return session.lease(() -> {
            var complete = new java.util.concurrent.atomic.AtomicBoolean();
            var lease = resources.modify(method, id(), call ->
                    complete.get() ? call.proceed() : callback.invoke(call));
            return new com.nice.mm.core.lifecycle.DeferredCleanup() {
                @Override public synchronized void close() throws Exception {
                    if (complete.get() || !detached.getAsBoolean()) return;
                    lease.close();
                    if (!(lease instanceof com.nice.mm.core.lifecycle.DeferredCleanup deferred)
                            || deferred.cleanupComplete()) complete.set(true);
                }
                @Override public boolean cleanupComplete() { return complete.get(); }
            };
        });
    }
    /** Releasable specified-mode subscription; uses the same approved shared/independent targets. */
    public AutoCloseable specifiedMentionModification(Executable method, FeatureInterceptor callback) throws Exception {
        requireActive();
        if (!MentionExtensionSettings.ID.equals(id())) throw new IllegalArgumentException("Wrong specified mention owner");
        return session.lease(() -> resources.modify(method, id(), call ->
                isActive() ? callback.invoke(call) : call.proceed()));
    }
    /** Reviewed plugin adapter: individually releasable, with raw script access kept exclusive. */
    public AutoCloseable exclusiveModification(Executable method, FeatureInterceptor callback) throws Exception {
        requireActive();
        return session.lease(() -> resources.exclusiveModification(method, id(), call ->
                isActive() ? callback.invoke(call) : call.proceed()));
    }
    /** Internal roster journal lease; the generic script hook API cannot enter this route. */
    public AutoCloseable plRoomCommitObservation(Executable method, FeatureInterceptor callback) throws Exception {
        requireActive();
        if (!ScriptPluginSettings.ID.equals(id())) throw new IllegalArgumentException("Wrong roster owner");
        return session.lease(() -> resources.plRoomCommitObservation(method, id(), call ->
                isActive() ? callback.invoke(call) : call.proceed()));
    }

    /** PL callback is inactive on close; only the shared native stale-row guard may outlive it. */
    @SuppressWarnings("try")
    public AutoCloseable plPlusMenuModification(Executable method, FeatureInterceptor callback,
            java.util.function.BooleanSupplier uiDetached) throws Exception {
        requireActive();
        return session.lease(() -> {
            var lease = resources.plPlusMenuModification(method, id(), call ->
                    isActive() ? callback.invoke(call) : call.proceed());
            return new com.nice.mm.core.lifecycle.DeferredCleanup() {
                private boolean complete;
                @Override public synchronized void close() throws Exception {
                    if (complete || !uiDetached.getAsBoolean()) return;
                    lease.close();
                    complete = !(lease instanceof com.nice.mm.core.lifecycle.DeferredCleanup deferred)
                            || deferred.cleanupComplete();
                }
                @Override public synchronized boolean cleanupComplete() { return complete; }
            };
        });
    }

    /** Synchronous successful-call observation; receivers and arguments must not escape. */
    public void after(Executable method, Consumer<FeatureInvocation> callback) throws Exception {
        requireActive();
        session.acquire(() -> resources.after(method, id(), guard(callback)));
    }
    /** Individually releasable success observer for a feature's phase-aware native adapter. */
    public AutoCloseable successfulObservation(Executable method, Consumer<FeatureInvocation> callback) throws Exception {
        requireActive();
        return session.lease(() -> resources.after(method, id(), guard(callback)));
    }
    /** Shared native hook, with an override confined to one synchronous worker call. */
    public ScopedHook scoped(Executable method) throws Exception {
        requireActive();
        return session.acquire(() -> resources.scoped(method, id()));
    }
    /** One Q0 subscription and one child scope in the parent. The child owns all per-turn resources. */
    public void quoteXiaoweiTurns(FeatureRegistry.Installer installer) throws Exception {
        requireActive();
        if (!QuoteXiaoweiSettings.ID.equals(id())) throw new IllegalArgumentException("Wrong quote turn owner");
        session.installTurns(definition.resourceLimit() - 2, child -> installer.install(
                new FeatureContext(definition, configuration, child, resources, errors, environment, authorized)), this::reportCleanup);
    }
    /** Abort a partially installed generation even if a component catches the original failure. */
    public void abortInstallation() { session.abortInstallation(); }
    /** Account replacement closes the old generation before asking the control worker to refresh. */
    public void requestReinstallation() {
        if (session.abortInstallation()) resources.requestReinstallation(id());
    }
    /** A late resource-exit event asks the existing control worker to retry this generation's cleanup. */
    public void requestCleanup() { resources.requestReinstallation(id()); }
    public void report(Throwable failure) {
        if (isActive()) reportCleanup(failure);
    }
    /** Admitted cleanup remains observable after invalidation, without reviving business callbacks. */
    public void reportCleanup(Throwable failure) {
        try { errors.accept(failure); } catch (Throwable ignored) { /* Reporting cannot interrupt resource release. */ }
    }
    @FunctionalInterface public interface Registration { AutoCloseable register() throws Exception; }
    /** Register platform listeners with guarded callbacks and a matching unregister handle. */
    public void listen(Registration registration) throws Exception {
        Objects.requireNonNull(registration);
        requireActive();
        session.acquire(() -> resources.own(id(), Objects.requireNonNull(registration.register())));
    }
    /** Late ownership transfer still closes the supplied resource immediately on rejection. */
    public void own(AutoCloseable handle) throws Exception {
        session.own(resources.own(id(), Objects.requireNonNull(handle)));
    }
}
