package com.nice.mm.runtime;

import com.nice.mm.core.lifecycle.*;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Executable;
import java.util.function.Consumer;

/** One budget domain per host runtime. Business resources must be owned by feature sessions. */
public final class RuntimeServices implements com.nice.mm.core.feature.FeatureResources, AutoCloseable {
    private final com.nice.mm.core.host.HostCapabilities capabilities =
            new com.nice.mm.core.host.HostCapabilities(32, 128);
    public void initializeHost(android.app.Application application) throws Exception {
        var identity = com.nice.mm.runtime.host.HostEnvironment.capture(application);
        capabilities.register(com.nice.mm.runtime.host.HostDomains.DIRECTORY,
                () -> com.nice.mm.runtime.host.HostLocators.directory(identity));
        capabilities.register(com.nice.mm.runtime.host.HostDomains.DEX,
                () -> com.nice.mm.runtime.host.HostLocators.open(identity));
    }
    @Override public <T extends AutoCloseable> com.nice.mm.core.host.CapabilityLease<T> capability(
            com.nice.mm.core.host.CapabilityKey<T> key) throws Exception {
        com.nice.mm.runtime.host.HostEnvironment.requireWorker();
        return capabilities.acquire(key);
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
    private final SharedTasks tasks = new SharedTasks(2, 32, 128);
    private static final ResourceBudget PAYMENT_HANDLES = new ResourceBudget(128, 64, 8);
    private final ResourceBudget handles = new ResourceBudget(512, 32, 128);
    private final ResourceBudget cacheBytes = new ResourceBudget(8L * 1024 * 1024, 1024 * 1024, 128);
    private final SharedHooks<Executable, Executable> hooks;
    private final XposedInterface api;
    private final Consumer<Throwable> errors;
    private final ModificationTargets modifying = new ModificationTargets();

    /** Reviewed physical-target partitions. One owner cannot spend another owner's capacity. */
    static final class ModificationTargets {
        static final java.util.Map<String, Integer> LIMITS = java.util.Map.of(
                "mention_extension", 16, "anti_recall", 16, "auto_redpacket", 32,
                "auto_transfer", 8, "custom_balance", 24, "database_write_sharing", 3,
                "payment_message_sharing", 2, "chat_binding_observers", 8, "native_system_notice", 2);
        private final java.util.Map<Executable, String> targets = new java.util.HashMap<>();
        private final java.util.Map<String, Integer> owners = new java.util.HashMap<>();

        synchronized AutoCloseable reserve(Executable method, String owner) {
            java.util.Objects.requireNonNull(method);
            java.util.Objects.requireNonNull(owner);
            if (targets.containsKey(method)) throw new ModificationTargetConflict();
            Integer limit = LIMITS.get(owner);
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
    private final SharedPaymentMessages paymentMessages;
    private static final ResourceBudget TRANSFER_HANDLES = new ResourceBudget(128, 64, 8);
    public RuntimeServices(XposedInterface api, Consumer<Throwable> errors) {
        this.api = api;
        this.errors = errors;
        databaseWrites = new SharedDatabaseWrites(
                (method, callback) -> modifyExclusive(method, "database_write_sharing", callback),
                handles, paymentTargets, errors);
        paymentMessages = new SharedPaymentMessages(
                (method, callback) -> modifyExclusive(method, "payment_message_sharing", callback),
                handles, paymentTargets, errors);
        hooks = new SharedHooks<>(64, 256, 8, 128, (method, dispatch) -> {
            XposedInterface.HookHandle handle = api.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        // Observation after successful invocation only; no host objects escape through the event.
                        dispatch.accept(method);
                        return result;
                    });
            return handle::unhook;
        }, errors);
    }
    public TaskOwner tasks(String feature, Consumer<Throwable> errors) {
        return tasks.open(feature, 4, errors);
    }
    public <K, V> BudgetCache<K, V> cache(String feature) {
        return new BudgetCache<>(cacheBytes, feature, 64);
    }
    /** Retain this lease in the feature session; failed cleanup retains its global reservation. */
    public AutoCloseable own(String feature, AutoCloseable handle) throws Exception {
        ResourceBudget budget = feature.equals("auto_redpacket") ? PAYMENT_HANDLES : feature.equals("auto_transfer") ? TRANSFER_HANDLES : handles;
        AutoCloseable permit;
        try { permit = budget.reserve(feature, 1); }
        catch (RuntimeException rejected) {
            try { handle.close(); } catch (Exception cleanup) { rejected.addSuppressed(cleanup); }
            throw rejected;
        }
        return new DeferredCleanup() {
            private boolean closed;
            @Override public synchronized boolean cleanupComplete() { return closed; }
            @Override public synchronized void close() throws Exception {
                if (closed) return;
                handle.close();
                if (handle instanceof DeferredCleanup deferred && !deferred.cleanupComplete()) return;
                permit.close();
                closed = true;
            }
        };
    }
    public AutoCloseable observe(Executable method, String feature, Consumer<Executable> callback) throws Exception {
        return hooks.subscribe(method, feature, callback);
    }
    /** Only reviewed database-write and payment-message targets share modifying owners. */
    public AutoCloseable modify(Executable method, String feature,
            com.nice.mm.core.feature.FeatureInterceptor callback) throws Exception {
        if (SharedPaymentMessages.accepts(method, feature)) return paymentMessages.subscribe(method, feature, callback);
        if (SharedDatabaseWrites.accepts(method, feature)) return databaseWrites.subscribe(method, feature, callback);
        return modifyExclusive(method, feature, callback);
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
                        Object[] original = chain.getArgs().toArray();
                        Object[] arguments = original.clone();
                        final class Invocation implements com.nice.mm.core.feature.FeatureInvocation {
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
                            public void argument(int index, Object value) { arguments[index] = value; }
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
    private final java.util.Map<Executable, CallTarget> callObservers = new java.util.HashMap<>();
    private static final class CallTarget {
        final java.util.concurrent.CopyOnWriteArrayList<Consumer<com.nice.mm.core.feature.FeatureInvocation>> callbacks =
                new java.util.concurrent.CopyOnWriteArrayList<>();
        AutoCloseable hook;
    }
    @Override public AutoCloseable after(Executable method, String feature,
            Consumer<com.nice.mm.core.feature.FeatureInvocation> callback) throws Exception {
        AutoCloseable permit = handles.reserve(feature, 1);
        final CallTarget target;
        try {
            synchronized (callObservers) {
                CallTarget found = callObservers.get(method);
                if (found == null) {
                    found = new CallTarget();
                    CallTarget installed = found;
                    found.hook = modify(method, "chat_binding_observers", call -> {
                        Object result = call.proceed();
                        for (var observer : installed.callbacks) {
                            try { observer.accept(call); } catch (Throwable failure) { try { errors.accept(failure); } catch (Throwable ignored) { /* Isolate observer errors. */ } }
                        }
                        return result;
                    });
                    callObservers.put(method, found);
                }
                found.callbacks.add(callback);
                target = found;
            }
        } catch (Exception failure) { permit.close(); throw failure; }
        return new AutoCloseable() {
            private boolean closed;
            @Override public synchronized void close() throws Exception {
                if (closed) return;
                synchronized (callObservers) {
                    target.callbacks.remove(callback);
                    if (target.callbacks.isEmpty()) {
                        target.hook.close();
                        callObservers.remove(method);
                    }
                }
                permit.close(); closed = true;
            }
        };
    }
    private final java.util.Map<Executable, ScopedTarget> scoped = new java.util.HashMap<>();
    private static final class ScopedTarget {
        final ThreadLocal<com.nice.mm.core.feature.FeatureInterceptor> current = new ThreadLocal<>();
        AutoCloseable hook;
        int users;
    }
    /** Only adapters explicitly requesting this capability share the modification target. */
    @Override public com.nice.mm.core.feature.ScopedHook scoped(Executable method, String feature) throws Exception {
        final ScopedTarget target;
        final AutoCloseable permit = handles.reserve(feature, 1);
        try {
            synchronized (scoped) {
                ScopedTarget found = scoped.get(method);
                if (found == null) {
                    found = new ScopedTarget();
                    ScopedTarget installed = found;
                    found.hook = modify(method, "native_system_notice", call -> {
                        var callback = installed.current.get();
                        return callback == null ? call.proceed() : callback.invoke(call);
                    });
                    scoped.put(method, found);
                }
                found.users++;
                target = found;
            }
        } catch (Exception failure) { permit.close(); throw failure; }
        return new com.nice.mm.core.feature.ScopedHook() {
            private volatile boolean closed;
            public <T> T call(com.nice.mm.core.feature.FeatureInterceptor interceptor,
                              java.util.concurrent.Callable<T> work) throws Exception {
                if (closed) throw new java.util.concurrent.RejectedExecutionException("Scope closed");
                var previous = target.current.get();
                target.current.set(java.util.Objects.requireNonNull(interceptor));
                try { return work.call(); }
                finally {
                    if (previous == null) target.current.remove();
                    else target.current.set(previous);
                }
            }
            @Override public void close() throws Exception {
                synchronized (scoped) {
                    if (closed) return;
                    if (target.users == 1) {
                        target.hook.close();
                        scoped.remove(method);
                    }
                    target.users--;
                    closed = true;
                }
                permit.close();
            }
        };
    }
    @Override public void close() {
        recovery = null;
        try { capabilities.close(); } finally { try { tasks.close(); } finally { hooks.close(); } }
    }
}
