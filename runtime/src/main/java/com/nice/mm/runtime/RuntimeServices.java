package com.nice.mm.runtime;

import com.nice.mm.core.lifecycle.*;
import com.nice.mm.core.feature.FeatureBudget;
import com.nice.mm.core.feature.FeatureEnvironment;
import com.nice.mm.core.host.HostIdentity;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureResourcePlan;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Executable;
import java.util.function.Consumer;

/** One budget domain per host runtime. Business resources must be owned by feature sessions. */
public final class RuntimeServices implements com.nice.mm.core.feature.FeatureResources, AutoCloseable {
    private static final Object[] NO_ARGUMENTS = {};
    private final FeatureResourcePlan plan;
    private final com.nice.mm.core.host.HostCapabilities capabilities;
    private final ResourceBudget capabilityLeases, scopedSubscriptions;
    private volatile HostIdentity hostIdentity;
    private volatile android.app.Application hostApplication;
    private volatile boolean hostInvalidated;
    private boolean hostInitializationAttempted;
    private static final FeatureEnvironment UNKNOWN = HostCapabilityManifest.forHost(null);
    private volatile FeatureEnvironment environment = UNKNOWN;
    public FeatureEnvironment hostEnvironment() { return hostInvalidated ? UNKNOWN : environment; }
    /** Called only on the event-driven control worker, never from native/UI callbacks. */
    public boolean hostCurrent() {
        if (hostInvalidated || hostIdentity == null || hostApplication == null) return false;
        try {
            HostEnvironment.requireCurrent(hostApplication, hostIdentity);
            return true;
        } catch (IllegalStateException changed) { hostInvalidated = true; return false; }
    }
    public long hostVersion() { return hostIdentity == null ? 0L : hostIdentity.version(); }
    public synchronized void initializeHost(android.app.Application application) throws Exception {
        java.util.Objects.requireNonNull(application);
        if (hostInitializationAttempted) throw new IllegalStateException("Host identity initialization is one-shot");
        hostInitializationAttempted = true;
        var identity = HostEnvironment.capture(application);
        try {
            capabilities.register(com.nice.mm.runtime.host.HostDomains.DIRECTORY, () -> {
                HostIdentity owner = hostIdentity;
                HostEnvironment.requireCurrent(application, owner);
                return com.nice.mm.runtime.host.HostLocators.directory(owner);
            });
            capabilities.register(com.nice.mm.runtime.host.HostDomains.DEX, () -> {
                // Pin this instance, not the mutable field, in the locator's cache validator.
                HostIdentity owner = hostIdentity;
                return com.nice.mm.runtime.host.HostLocators.open(owner,
                        () -> HostEnvironment.requireCurrent(application, owner));
            });
            capabilities.register(com.nice.mm.runtime.host.HostDomains.HOME_BAR_RENDER,
                    () -> new com.nice.mm.runtime.host.homebar.HomeBarRenderResources(cacheBytes, cacheEntries));
            hostApplication = application;
            hostIdentity = identity;
            environment = HostCapabilityManifest.forHost(identity);
        } catch (Exception | Error failure) {
            hostInvalidated = true;
            throw failure;
        }
    }
    /** Called by the main-process control worker only after all previous owners have retired. */
    synchronized boolean rebindHost() throws Exception {
        HostIdentity previous = hostIdentity;
        if (!hostInvalidated || previous == null || hostApplication == null || !capabilities.idle()) return false;
        var next = HostEnvironment.capture(hostApplication);
        if (!next.profile().recognized() || !previous.process().equals(next.process())
                || !"com.tencent.mm".equals(next.process())
                || previous.profile().recognized() && previous.profile() != next.profile()) return false;
        HostEnvironment.requireCurrent(hostApplication, next);
        environment = HostCapabilityManifest.forHost(next);
        hostIdentity = next;
        hostInvalidated = false;
        return true;
    }
    @Override public <T extends AutoCloseable> com.nice.mm.core.host.CapabilityLease<T> capability(
            com.nice.mm.core.host.CapabilityKey<T> key) throws Exception {
        HostEnvironment.requireWorker();
        if (hostInvalidated) throw new java.util.concurrent.RejectedExecutionException("Retired host");
        return capabilities.acquire(key);
    }
    @Override public <T extends AutoCloseable> com.nice.mm.core.host.CapabilityLease<T> capability(
            com.nice.mm.core.host.CapabilityKey<T> key, String feature) throws Exception {
        AutoCloseable permit = capabilityLeases.reserve(feature, 1);
        final com.nice.mm.core.host.CapabilityLease<T> lease;
        try { lease = capability(key); }
        catch (Exception | Error failure) { permit.close(); throw failure; }
        class BudgetedLease implements com.nice.mm.core.host.CapabilityLease<T>, DeferredCleanup {
            private boolean closed;
            public T get() { return lease.get(); }
            public synchronized void close() throws Exception {
                if (closed) return;
                lease.close();
                if (lease instanceof DeferredCleanup deferred && !deferred.cleanupComplete()) return;
                permit.close(); closed = true;
            }
            public synchronized boolean cleanupComplete() { return closed; }
        }
        return new BudgetedLease();
    }
    @Override public void validateDefinition(com.nice.mm.core.feature.FeatureDefinition definition) {
        if (!plan.budget(definition.id()).equals(definition.budget()))
            throw new IllegalArgumentException("Runtime resource declaration mismatch");
    }
    @Override public String moduleApkPath() {
        var info = api.getModuleApplicationInfo();
        if (info == null || info.sourceDir == null || info.sourceDir.isEmpty())
            throw new IllegalStateException("Module package path unavailable");
        return info.sourceDir;
    }
    private volatile Runnable recovery;
    public void setRecovery(Runnable callback) { recovery = java.util.Objects.requireNonNull(callback); }
    @Override public void requestReinstallation(String feature) {
        Runnable callback = recovery;
        if (callback == null) throw new IllegalStateException("Feature recovery unavailable");
        callback.run();
    }
    private final SharedTasks tasks;
    private static final ResourceBudget PAYMENT_HANDLES = new ResourceBudget(128, 64, 8);
    private final ResourceBudget handles, ownedHandles;
    private final ResourceBudget cacheBytes, cacheEntries, observations, afterSubscriptions;
    private final SharedHooks<Executable, com.nice.mm.core.feature.FeatureInvocation> hooks;
    private final XposedInterface api;
    private final Consumer<Throwable> errors;
    private final ModificationTargets modifying;

    /** Reviewed physical-target partitions. One owner cannot spend another owner's capacity. */
    static final class ModificationTargets {
        static final java.util.Map<String, Integer> LIMITS = new FeatureResourcePlan(FeatureDefinitions.all()).modifyingPartitions();
        private final java.util.Map<String, Integer> limits;
        private final java.util.Set<Executable> observations = new java.util.HashSet<>();
        ModificationTargets(java.util.Map<String, Integer> limits) { this.limits = java.util.Map.copyOf(limits); }
        synchronized AutoCloseable observe(Executable method) {
            if (targets.containsKey(method) || !observations.add(method)) throw new ModificationTargetConflict();
            return () -> { synchronized (ModificationTargets.this) { observations.remove(method); } };
        }
        private final java.util.Map<Executable, String> targets = new java.util.HashMap<>();
        private final java.util.Map<String, Integer> owners = new java.util.HashMap<>();

        synchronized AutoCloseable reserve(Executable method, String owner) {
            java.util.Objects.requireNonNull(method);
            java.util.Objects.requireNonNull(owner);
            if (targets.containsKey(method) || observations.contains(method)) throw new ModificationTargetConflict();
            Integer limit = limits.get(owner);
            if (limit == null) throw new ModificationOwnerUnsupported();
            int previous = owners.getOrDefault(owner, 0);
            if (previous >= limit) throw new ModificationCapacityExceeded();
            AutoCloseable reservation = new AutoCloseable() {
                private boolean closed;
                @Override public void close() {
                    synchronized (ModificationTargets.this) {
                        if (closed) return;
                        targets.remove(method);
                        int remaining = owners.get(owner) - 1;
                        if (remaining == 0) owners.remove(owner); else owners.put(owner, remaining);
                        closed = true;
                    }
                }
            };
            targets.put(method, owner);
            owners.put(owner, previous + 1);
            return reservation;
        }
        synchronized int size() { return targets.size(); }
        synchronized int observationSize() { return observations.size(); }
        synchronized int used(String owner) { return owners.getOrDefault(owner, 0); }
    }
    private static final class ModificationTargetConflict extends java.util.concurrent.RejectedExecutionException {
        private static final long serialVersionUID = 1L;
    }
    private static final class ModificationCapacityExceeded extends java.util.concurrent.RejectedExecutionException {
        private static final long serialVersionUID = 1L;
    }
    private static final class ModificationOwnerUnsupported extends java.util.concurrent.RejectedExecutionException {
        private static final long serialVersionUID = 1L;
    }
    private static final ResourceBudget paymentTargets = new ResourceBudget(64, 32, 8);
    private final SharedDatabaseWrites databaseWrites;
    private final SharedChatBindings groupTransactions;
    private final SharedChatBindings groupNoticeTargets;
    private final SharedChatBindings plusMenuTargets;
    private final SharedChatBindings messageInserts;
    private final SharedChatBindings messageSources;
    private final SharedChatBindings databaseQueries;
    private final SharedPaymentMessages paymentMessages;
    private final SharedChatBindings redPacketScenes;
    private final SharedChatNameBindings chatNameBindings;
    private final SharedBeforeTransferQueries beforeTransferQueries;
    private final SharedChatBindings chatBindings;
    private final SharedChatBindings quoteSendTargets;
    private final SharedChatBindings forwardTargets;
    private final SharedAvatarTargets avatarTargets;
    private final SharedChatBindings gameEmojiTargets;
    private final SharedChatBindings homeSurfaceTargets;
    private final SharedChatBindings viewGroupTouchTargets;
    private final SharedChatBindings floatingTargets;
    private final SharedChatBindings entryLifecycleTargets;
    private final SharedChatBindings homeBarTargets;
    private final SharedChatBindings eventDispatch;
    private final SharedSnsTargets snsTargets;
    private static final ResourceBudget TRANSFER_HANDLES = new ResourceBudget(128, 64, 8);
    public RuntimeServices(XposedInterface api, Consumer<Throwable> errors) {
        this(api, errors, FeatureDefinitions.all());
    }
    RuntimeServices(XposedInterface api, Consumer<Throwable> errors,
                    java.util.Collection<com.nice.mm.core.feature.FeatureDefinition> definitions) {
        this.api = java.util.Objects.requireNonNull(api);
        this.errors = java.util.Objects.requireNonNull(errors);
        plan = new FeatureResourcePlan(definitions);
        modifying = new ModificationTargets(plan.modifyingPartitions());
        handles = new ResourceBudget(plan.handlePartitions());
        ownedHandles = new ResourceBudget(plan.partitions(FeatureBudget::ownedHandles));
        cacheBytes = new ResourceBudget(plan.partitions(FeatureBudget::cacheBytes));
        cacheEntries = new ResourceBudget(plan.partitions(FeatureBudget::cacheEntries));
        observations = new ResourceBudget(plan.partitions(FeatureBudget::observations));
        afterSubscriptions = new ResourceBudget(plan.partitions(FeatureBudget::afterTargets));
        capabilityLeases = new ResourceBudget(plan.partitions(FeatureBudget::capabilityLeases));
        scopedSubscriptions = new ResourceBudget(plan.partitions(FeatureBudget::scopedTargets));
        capabilities = new com.nice.mm.core.host.HostCapabilities(32, Math.max(1, Math.toIntExact(plan.total(FeatureBudget::capabilityLeases))));
        tasks = new SharedTasks(2, plan.partitions(FeatureBudget::taskSlots));
        databaseWrites = new SharedDatabaseWrites(
                (method, callback) -> modifyExclusive(method, "database_write_sharing", callback),
                handles, paymentTargets, errors);
        plusMenuTargets = new SharedChatBindings(
                (method, callback) -> modifyExclusive(method, "plus_menu_sharing", call ->
                        method.getName().equals("onItemClick") && PlusMenuRowStamp.stale(call)
                                ? null : callback.invoke(call)),
                handles, errors, SharedPlusMenuTargets::accepts, 2, SharedPlusMenuTargets::order);
        messageInserts = new SharedChatBindings(
                (method, callback) -> modifyExclusive(method, "message_insert_sharing", callback),
                handles, errors, RuntimeServices::messageInsert, 1,
                (method, owner) -> owner.equals("mention_extension") ? 0 : owner.equals("secure_message") ? 1 : 2);
        messageSources = new SharedChatBindings(
                (method, callback) -> modifyExclusive(method, "message_source_sharing", callback),
                handles, errors, SharedMessageSourceTargets::accepts, SharedMessageSourceTargets.CAPACITY,
                SharedMessageSourceTargets::order);
        groupNoticeTargets = new SharedChatBindings(
                (method, callback) -> modifyExclusive(method, "group_notice_link_sharing", callback),
                handles, errors, SharedGroupNoticeTargets::accepts, 1, SharedGroupNoticeTargets::order);
        groupTransactions = new SharedChatBindings(
                (method, callback) -> modifyExclusive(method, "database_transaction_sharing", callback),
                handles, errors, SharedGroupTransactionTargets::acceptsManaged,
                SharedGroupTransactionTargets.CAPACITY, SharedGroupTransactionTargets::order);
        databaseQueries = new SharedChatBindings(
                (method, callback) -> modifyExclusive(method, "database_query_sharing", callback),
                handles, errors, SharedDatabaseQueries::accepts, 12);
        chatBindings = new SharedChatBindings(
                (method, callback) -> modifyExclusive(method, "chat_message_binding", callback), handles, errors);
        quoteSendTargets = new SharedChatBindings(
                (method, callback) -> modifyExclusive(method, "quote_send_sharing", callback),
                handles, errors, SharedQuoteSendTargets::accepts, 1, SharedQuoteSendTargets::order);
        forwardTargets = new SharedChatBindings(
                (method, callback) -> modifyExclusive(method, "forward_menu_sharing", callback),
                handles, errors, SharedForwardTargets::accepts, 11, SharedForwardTargets::order);
        avatarTargets = new SharedAvatarTargets(
                (method, callback) -> modifyExclusive(method, "avatar_shape_sharing", callback), handles, errors);
        gameEmojiTargets = new SharedChatBindings(
                (method, callback) -> modifyExclusive(method, "game_emoji_send_sharing", callback),
                handles, errors, SharedGameEmojiTargets::accepts, 1);
        homeSurfaceTargets = new SharedChatBindings(
                (method, callback) -> modifyExclusive(method, "home_surface_sharing", callback),
                handles, errors, SharedHomeSurfaceTargets::acceptsAfter, 5);
        viewGroupTouchTargets = new SharedChatBindings(
                (method, callback) -> modifyExclusive(method, "view_group_touch_sharing", callback),
                handles, errors, SharedViewGroupTouchTargets::accepts, 3);
        floatingTargets = new SharedChatBindings(
                (method, callback) -> modifyExclusive(method, "floating_surface_sharing", callback),
                handles, errors, SharedFloatingTargets::accepts, SharedFloatingTargets.CAPACITY, SharedFloatingTargets::order);
        entryLifecycleTargets = new SharedChatBindings(
                (method, callback) -> modifyExclusive(method, "entry_lifecycle_sharing", callback),
                handles, errors, SharedEntryLifecycleTargets::acceptsAfter,
                SharedEntryLifecycleTargets.CAPACITY, SharedEntryLifecycleTargets::order);
        homeBarTargets = new SharedChatBindings(
                (method, callback) -> modifyExclusive(method, "home_bar_sharing", callback),
                handles, errors, SharedHomeBarTargets::accepts, SharedHomeBarTargets.CAPACITY);
        eventDispatch = new SharedChatBindings(
                (method, callback) -> modifyExclusive(method, "event_dispatch_sharing", callback),
                handles, errors, (method, owner) -> SharedEventDispatch.acceptsModify(method, owner)
                        || SharedEventDispatch.acceptsAfter(method, owner), 1);
        redPacketScenes = new SharedChatBindings(
                (method, callback) -> modifyExclusive(method, "red_packet_scene_sharing", callback),
                handles, errors, SharedRedPacketSceneTargets::accepts,
                SharedRedPacketSceneTargets.CAPACITY, SharedRedPacketSceneTargets::order);
        paymentMessages = new SharedPaymentMessages(
                (method, callback) -> modifyExclusive(method, "payment_message_sharing", callback),
                handles, paymentTargets, errors);
        chatNameBindings = new SharedChatNameBindings(
                (method, callback) -> modifyExclusive(method, "chat_name_sharing", callback), handles, errors);
        beforeTransferQueries = new SharedBeforeTransferQueries(
                (method, callback) -> modifyExclusive(method, "before_transfer_sharing", callback), handles, errors);
        snsTargets = new SharedSnsTargets(
                (method, callback) -> modifyExclusive(method, "sns_fake_shared", callback), handles, errors);
        var observerPartitions = plan.partitions(budget -> (long) budget.observations() + budget.afterTargets());
        hooks = new SharedHooks<>(Math.toIntExact(plan.total(budget -> (long) budget.observations() + budget.afterTargets())),
                observerPartitions, (method, dispatch) -> {
            AutoCloseable physicalPermit = modifying.observe(method);
            final AutoCloseable handlePermit;
            try { handlePermit = handles.reserve("chat_binding_observers", 1); }
            catch (Exception | Error failure) { physicalPermit.close(); throw failure; }
            try {
                XposedInterface.HookHandle handle = api.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PASSTHROUGH).intercept(chain -> {
                            Object result = chain.proceed();
                            dispatch.accept(new com.nice.mm.core.feature.FeatureInvocation() {
                                public Object result() { return result; }
                                public Object receiver() { return chain.getThisObject(); }
                                public Object argument(int index) { return chain.getArgs().get(index); }
                                public int argumentCount() { return chain.getArgs().size(); }
                                public void argument(int index, Object value) { throw readOnly(); }
                                public Object proceed() { throw readOnly(); }
                                public Object proceedWith(Object receiver, Object[] arguments) { throw readOnly(); }
                                private UnsupportedOperationException readOnly() {
                                    return new UnsupportedOperationException("Successful-call observation is read-only");
                                }
                            });
                            return result;
                        });
                return () -> { handle.unhook(); handlePermit.close(); physicalPermit.close(); };
            } catch (Exception | Error failure) { handlePermit.close(); physicalPermit.close(); throw failure; }
        }, errors);
    }

    public TaskOwner tasks(String feature, Consumer<Throwable> errors) {
        return tasks.open(feature, plan.budget(feature).taskSlots(), errors);
    }
    public <K, V> BudgetCache<K, V> cache(String feature) {
        return new BudgetCache<>(cacheBytes, cacheEntries, feature, plan.budget(feature).cacheEntries());
    }
    /** Retain this lease in the feature session; failed cleanup retains its global reservation. */
    public AutoCloseable own(String feature, AutoCloseable handle) throws Exception {
        ResourceBudget budget = feature.equals("auto_redpacket") ? PAYMENT_HANDLES : feature.equals("auto_transfer") ? TRANSFER_HANDLES : handles;
        final AutoCloseable declared;
        try { declared = ownedHandles.reserve(feature, 1); }
        catch (RuntimeException rejected) {
            try { handle.close(); } catch (Exception | Error cleanup) { rejected.addSuppressed(cleanup); }
            throw rejected;
        }
        final AutoCloseable permit;
        try { permit = budget.reserve(feature, 1); }
        catch (RuntimeException rejected) {
            declared.close();
            try { handle.close(); } catch (Exception | Error cleanup) { rejected.addSuppressed(cleanup); }
            throw rejected;
        }
        return new DeferredCleanup() {
            private boolean closed;
            @Override public synchronized boolean cleanupComplete() { return closed; }
            @Override public synchronized void close() throws Exception {
                if (closed) return;
                handle.close();
                if (handle instanceof DeferredCleanup deferred && !deferred.cleanupComplete()) return;
                permit.close(); declared.close();
                closed = true;
            }
        };
    }
    public AutoCloseable observe(Executable method, String feature, Consumer<Executable> callback) throws Exception {
        return subscribeObservation(method, feature, call -> callback.accept(method), observations);
    }
    // The stored-message observer must be inside the mention interceptor. Only native success
    // reaches it, including when mention processing changes the arguments or skips insertion.
    private static boolean messageInsert(Executable target, String owner) {
        if (!(owner.equals("mention_extension") || owner.equals("script_plugins") || owner.equals("secure_message"))
                || !(target instanceof java.lang.reflect.Method method) || method.getReturnType() != long.class
                || java.lang.reflect.Modifier.isStatic(method.getModifiers())) return false;
        String type = method.getDeclaringClass().getName();
        Class<?>[] args = method.getParameterTypes();
        return type.equals("com.tencent.mm.storage.f9") && method.getName().equals("Bb") && args.length == 2
                && args[0].getName().equals("com.tencent.mm.storage.e9") && args[1] == boolean.class
                || type.equals("com.tencent.mm.storage.g9") && method.getName().equals("a") && args.length == 3
                && args[0].getName().equals("com.tencent.mm.storage.f9") && args[1] == boolean.class && args[2] == boolean.class;
    }
    /** Only exact targets and owners admitted by reviewed dedicated adapters share a native hook. */
    public AutoCloseable modify(Executable method, String feature,
            com.nice.mm.core.feature.FeatureInterceptor callback) throws Exception {
        if (SharedQuoteSendTargets.accepts(method, feature)) return quoteSendTargets.subscribe(method, feature, callback);
        if (SharedMessageSourceTargets.accepts(method, feature)) return messageSources.subscribe(method, feature, callback);
        if (messageInsert(method, feature)) {
            if (!feature.equals("mention_extension") && !feature.equals("secure_message"))
                throw new IllegalArgumentException("Stored message observation only");
            return messageInserts.subscribe(method, feature, callback);
        }
        if (SharedEventDispatch.acceptsModify(method, feature)) return eventDispatch.subscribe(method, feature, callback);
        if (SharedPlusMenuTargets.accepts(method, feature)) {
            if (com.nice.mm.core.feature.ScriptPluginSettings.ID.equals(feature))
                throw new IllegalArgumentException("PL plus-menu targets require the managed adapter");
            return plusMenuTargets.subscribe(method, feature, callback);
        }
        if (SharedGroupNoticeTargets.accepts(method, feature))
            return groupNoticeTargets.subscribe(method, feature, callback);
        if (SharedGroupTransactionTargets.accepts(method, feature))
            return groupTransactions.subscribe(method, feature, callback);
        if (SharedHomeBarTargets.accepts(method, feature)) return homeBarTargets.subscribe(method, feature, callback);
        if (SharedFloatingTargets.accepts(method, feature)) return floatingTargets.subscribe(method, feature, callback);
        if (SharedEntryLifecycleTargets.accepts(method, feature)) return entryLifecycleTargets.subscribe(method, feature, callback);
        if (SharedViewGroupTouchTargets.accepts(method, feature)) return viewGroupTouchTargets.subscribe(method, feature, callback);
        if (SharedHomeSurfaceTargets.accepts(method, feature)) return homeSurfaceTargets.subscribe(method, feature, callback);
        if (SharedGameEmojiTargets.accepts(method, feature)) return gameEmojiTargets.subscribe(method, feature, callback);
        if (SharedAvatarTargets.accepts(method, feature)) return avatarTargets.subscribe(method, feature, callback);
        if (SharedForwardTargets.accepts(method, feature)) return forwardTargets.subscribe(method, feature, callback);
        if (SharedSnsTargets.accepts(method, feature)) return snsTargets.subscribe(method, feature, callback);
        if (SharedChatNameBindings.accepts(method, feature)) return chatNameBindings.subscribe(method, feature, callback);
        if (SharedBeforeTransferQueries.accepts(method, feature))
            return beforeTransferQueries.subscribe(method, feature, callback);
        if (SharedChatBindings.accepts(method, feature)) return chatBindings.subscribe(method, feature, callback);
        if (SharedRedPacketSceneTargets.accepts(method, feature)) return subscribeRedPacketScene(method, feature, callback);
        if (SharedPaymentMessages.accepts(method, feature)) return paymentMessages.subscribe(method, feature, callback);
        if (SharedDatabaseWrites.acceptsAfter(method, feature))
            throw new IllegalArgumentException("Shared database writes are observation only");
        if (SharedDatabaseWrites.accepts(method, feature)) return databaseWrites.subscribe(method, feature, callback);
        if (SharedDatabaseQueries.accepts(method, feature)) return databaseQueries.subscribe(method, feature, callback);
        return modifyExclusive(method, feature, callback);
    }
    @Override public AutoCloseable plPlusMenuModification(Executable method, String feature,
            com.nice.mm.core.feature.FeatureInterceptor callback) throws Exception {
        if (!com.nice.mm.core.feature.ScriptPluginSettings.ID.equals(feature)
                || !SharedPlusMenuTargets.accepts(method, feature))
            throw new IllegalArgumentException("Unsupported PL plus-menu target");
        return plusMenuTargets.subscribe(method, feature, callback);
    }

    @Override public AutoCloseable exclusiveModification(Executable method, String feature,
            com.nice.mm.core.feature.FeatureInterceptor callback) throws Exception {
        if (SharedQuoteSendTargets.accepts(method, feature)) return quoteSendTargets.subscribe(method, feature, callback);
        if (SharedMessageSourceTargets.accepts(method, feature)) return messageSources.subscribe(method, feature, callback);
        if (messageInsert(method, feature)) throw new IllegalArgumentException("Managed insertion target");
        if (SharedPlusMenuTargets.accepts(method, feature)) {
            if (com.nice.mm.core.feature.ScriptPluginSettings.ID.equals(feature))
                throw new IllegalArgumentException("PL plus-menu targets require the managed adapter");
            return plusMenuTargets.subscribe(method, feature, callback);
        }
        if (SharedGroupNoticeTargets.accepts(method, feature))
            return groupNoticeTargets.subscribe(method, feature, callback);
        if (SharedGroupTransactionTargets.accepts(method, feature))
            return groupTransactions.subscribe(method, feature, callback);
        if (SharedHomeBarTargets.accepts(method, feature)) return homeBarTargets.subscribe(method, feature, callback);
        if (SharedFloatingTargets.accepts(method, feature)) return floatingTargets.subscribe(method, feature, callback);
        if (SharedEntryLifecycleTargets.accepts(method, feature)) return entryLifecycleTargets.subscribe(method, feature, callback);
        if (SharedViewGroupTouchTargets.accepts(method, feature)) return viewGroupTouchTargets.subscribe(method, feature, callback);
        if (SharedHomeSurfaceTargets.accepts(method, feature)) return homeSurfaceTargets.subscribe(method, feature, callback);
        if (SharedAvatarTargets.accepts(method, feature)) return avatarTargets.subscribe(method, feature, callback);
        if (SharedForwardTargets.accepts(method, feature)) return forwardTargets.subscribe(method, feature, callback);
        if (SharedSnsTargets.accepts(method, feature)) return snsTargets.subscribe(method, feature, callback);
        if (SharedDatabaseWrites.acceptsAfter(method, feature))
            throw new IllegalArgumentException("Shared database writes are observation only");
        return modifyExclusive(method, feature, callback);
    }

    @Override public AutoCloseable plRoomCommitObservation(Executable method, String feature,
            com.nice.mm.core.feature.FeatureInterceptor callback) throws Exception {
        if (SharedDatabaseWrites.acceptsScriptRoster(method, feature))
            return databaseWrites.subscribeScriptRoster(method, feature, callback);
        if (SharedGroupTransactionTargets.acceptsScriptRoster(method, feature))
            return groupTransactions.subscribe(method, feature, callback);
        throw new IllegalArgumentException("Unsupported PL room commit target");
    }

    private AutoCloseable subscribeRedPacketScene(Executable method, String feature,
            com.nice.mm.core.feature.FeatureInterceptor callback) throws Exception {
        AutoCloseable paymentPermit = feature.equals("auto_redpacket") ? paymentTargets.reserve(feature, 1) : null;
        try {
            AutoCloseable subscription = redPacketScenes.subscribe(method, feature, callback);
            return () -> { subscription.close(); if (paymentPermit != null) paymentPermit.close(); };
        } catch (Exception | Error failure) {
            if (paymentPermit != null) paymentPermit.close();
            throw failure;
        }
    }
    /** Reserve before installing; unreviewed modifying adapters cannot overwrite each other. */
    private AutoCloseable modifyExclusive(Executable method, String feature,
            com.nice.mm.core.feature.FeatureInterceptor callback) throws Exception {
        AutoCloseable physicalPermit = modifying.reserve(method, feature);
        ResourceBudget targetBudget = feature.equals("auto_redpacket") ? paymentTargets : null;
        final AutoCloseable targetPermit;
        try { targetPermit = targetBudget == null ? null : targetBudget.reserve(feature, 1); }
        catch (RuntimeException | Error error) {
            physicalPermit.close();
            throw error;
        }
        AutoCloseable permit;
        try { permit = handles.reserve(feature, 1); }
        catch (RuntimeException | Error error) {
            physicalPermit.close();
            if (targetPermit != null) targetPermit.close();
            throw error;
        }
        try {
            XposedInterface.HookHandle handle = api.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PASSTHROUGH).intercept(chain -> {
                        // Keep the entry snapshot isolated from the chain. Only a writer needs a rollback copy.
                        var source = chain.getArgs();
                        Object[] original = source.isEmpty() ? NO_ARGUMENTS : source.toArray();
                        final class Invocation implements com.nice.mm.core.feature.FeatureInvocation {
                            private Object[] arguments = original;
                            private boolean proceeded;
                            private Object result;
                            private Throwable hostFailure;
                            public Object result() {
                                if (!proceeded || hostFailure != null) throw new IllegalStateException("Invocation result unavailable");
                                return result;
                            }
                            public Object receiver() { return chain.getThisObject(); }
                            public Object argument(int index) { return arguments[index]; }
                            public int argumentCount() { return arguments.length; }
                            public void argument(int index, Object value) {
                                if (arguments == original) arguments = original.clone();
                                arguments[index] = value;
                            }
                            public Object proceed() throws Throwable { return proceedWith(receiver(), arguments); }
                            public Object proceedWith(Object receiver, Object[] args) throws Throwable {
                                if (proceeded) throw new IllegalStateException("Invocation already proceeded");
                                proceeded = true;
                                try {
                                    // API102 proceedWith requires an instance receiver; static calls retain their original receiver.
                                    result = receiver == chain.getThisObject() ? chain.proceed(args) : chain.proceedWith(receiver, args);
                                    return result;
                                }
                                catch (Throwable failure) { hostFailure = failure; throw failure; }
                            }
                        }
                        Invocation invocation = new Invocation();
                        try { return callback.invoke(invocation); }
                        catch (Throwable failure) {
                            if (invocation.hostFailure != null) throw invocation.hostFailure;
                            try { errors.accept(failure); } catch (RuntimeException ignored) { /* Isolate reporting. */ }
                            // Never repeat a completed native send/insert after a module post-hook failure.
                            return invocation.proceeded ? invocation.result : chain.proceed(original);
                        }
                    });
            return new AutoCloseable() {
                private boolean closed;
                @Override public synchronized void close() throws Exception {
                    if (closed) return;
                    handle.unhook();
                    permit.close();
                    if (targetPermit != null) targetPermit.close();
                    physicalPermit.close();
                    closed = true;
                }
            };
        } catch (Throwable error) {
            permit.close();
            if (targetPermit != null) targetPermit.close();
            physicalPermit.close();
            if (error instanceof Exception exception) throw exception;
            throw new IllegalStateException(error);
        }
    }
    @Override public AutoCloseable after(Executable method, String feature,
            Consumer<com.nice.mm.core.feature.FeatureInvocation> callback) throws Exception {
        if (SharedSnsTargets.acceptsAfter(method, feature)) {
            AutoCloseable quota = afterSubscriptions.reserve(feature, 1);
            try {
                AutoCloseable handle = snsTargets.subscribeAfter(method, feature, callback);
                return () -> { handle.close(); quota.close(); };
            } catch (Exception | Error failure) { quota.close(); throw failure; }
        }
        if (SharedDatabaseWrites.acceptsAfter(method, feature)) {
            AutoCloseable quota = afterSubscriptions.reserve(feature, 1);
            try {
                AutoCloseable handle = databaseWrites.after(method, feature, callback);
                return () -> { handle.close(); quota.close(); };
            } catch (Exception | Error failure) { quota.close(); throw failure; }
        }
        SharedChatBindings registry = feature.equals("script_plugins") && messageInsert(method, feature) ? messageInserts
                : SharedHomeBarTargets.accepts(method, feature) ? homeBarTargets
                : SharedFloatingTargets.accepts(method, feature) ? floatingTargets
                : SharedEntryLifecycleTargets.acceptsAfter(method, feature) ? entryLifecycleTargets
                : SharedEventDispatch.acceptsAfter(method, feature) ? eventDispatch
                : SharedHomeSurfaceTargets.acceptsAfter(method, feature) ? homeSurfaceTargets
                : SharedForwardTargets.accepts(method, feature) ? forwardTargets
                : SharedChatBindings.accepts(method, feature) ? chatBindings : null;
        if (registry != null) {
            AutoCloseable quota = afterSubscriptions.reserve(feature, 1);
            try {
                com.nice.mm.core.feature.FeatureInterceptor observation = call -> {
                    Object result = call.proceed();
                    callback.accept(new com.nice.mm.core.feature.FeatureInvocation() {
                        public Object receiver() { return call.receiver(); }
                        public Object argument(int index) { return call.argument(index); }
                        public int argumentCount() { return call.argumentCount(); }
                        public Object result() { return result; }
                        public void argument(int index, Object value) { throw new UnsupportedOperationException("Observation only"); }
                        public Object proceed() { throw new UnsupportedOperationException("Observation only"); }
                        public Object proceedWith(Object receiver, Object[] args) { throw new UnsupportedOperationException("Observation only"); }
                    });
                    return result;
                };
                if (registry == homeSurfaceTargets && feature.equals("monet_color"))
                    observation = SharedHomeSurfaceTargets.visibilityChanges(observation);
                AutoCloseable handle = registry.subscribe(method, feature, observation);
                return () -> { handle.close(); quota.close(); };
            } catch (Exception | Error failure) { quota.close(); throw failure; }
        }
        return subscribeObservation(method, feature, callback, afterSubscriptions);
    }
    private AutoCloseable subscribeObservation(Executable method, String feature,
            Consumer<com.nice.mm.core.feature.FeatureInvocation> callback, ResourceBudget phase) throws Exception {
        java.util.Objects.requireNonNull(callback);
        AutoCloseable quota = phase.reserve(feature, 1);
        final AutoCloseable handlePermit;
        try { handlePermit = handles.reserve(feature, 1); }
        catch (Exception | Error failure) { quota.close(); throw failure; }
        final AutoCloseable subscription;
        try { subscription = hooks.subscribe(method, feature, callback); }
        catch (Exception | Error failure) { handlePermit.close(); quota.close(); throw failure; }
        return new AutoCloseable() {
            private boolean closed;
            @Override public synchronized void close() throws Exception {
                if (closed) return;
                subscription.close(); handlePermit.close(); quota.close(); closed = true;
            }
        };
    }

    private final java.util.Map<Executable, ScopedTarget> scoped = new java.util.HashMap<>();
    private static final class ScopedTarget {
        final ThreadLocal<com.nice.mm.core.feature.FeatureInterceptor> current = new ThreadLocal<>();
        AutoCloseable hook;
        int users;
        boolean installing = true, closing;
    }
    /** Only adapters explicitly requesting this capability share the modification target. */
    @Override public com.nice.mm.core.feature.ScopedHook scoped(Executable method, String feature) throws Exception {
        AutoCloseable subscription = scopedSubscriptions.reserve(feature, 1);
        final AutoCloseable permit;
        try { permit = handles.reserve(feature, 1); }
        catch (Exception | Error failure) { subscription.close(); throw failure; }
        final ScopedTarget target;
        final boolean install;
        try {
            synchronized (scoped) {
                ScopedTarget found = scoped.get(method);
                if (found != null && (found.installing || found.closing))
                    throw new java.util.concurrent.RejectedExecutionException("Scoped hook transition pending");
                install = found == null;
                if (install) { found = new ScopedTarget(); scoped.put(method, found); }
                found.users++; target = found;
            }
            if (install) {
                try {
                    target.hook = modifyExclusive(method, "native_system_notice", call -> {
                        var callback = target.current.get();
                        return callback == null ? call.proceed() : callback.invoke(call);
                    });
                    synchronized (scoped) { target.installing = false; }
                } catch (Exception | Error failure) {
                    synchronized (scoped) { scoped.remove(method, target); }
                    throw failure;
                }
            }
        } catch (Exception | Error failure) { permit.close(); subscription.close(); throw failure; }
        return new com.nice.mm.core.feature.ScopedHook() {
            private volatile boolean closed;
            private volatile boolean retiring;
            public <T> T call(com.nice.mm.core.feature.FeatureInterceptor interceptor,
                              java.util.concurrent.Callable<T> work) throws Exception {
                if (closed || retiring) throw new java.util.concurrent.RejectedExecutionException("Scope closed");
                var previous = target.current.get();
                target.current.set(java.util.Objects.requireNonNull(interceptor));
                try { return work.call(); }
                finally { if (previous == null) target.current.remove(); else target.current.set(previous); }
            }
            @Override public synchronized void close() throws Exception {
                if (closed) return;
                boolean last;
                synchronized (scoped) {
                    if (!retiring) { retiring = true; target.users--; }
                    last = target.users == 0;
                    if (last) target.closing = true;
                }
                if (last) {
                    target.hook.close();
                    synchronized (scoped) { scoped.remove(method, target); }
                }
                permit.close(); subscription.close(); closed = true;
            }
        };
    }
    @Override public synchronized void close() {
        hostInvalidated = true;
        hostIdentity = null;
        hostApplication = null;
        recovery = null;
        try { capabilities.close(); } finally { try { tasks.close(); } finally { hooks.close(); } }
    }
}
