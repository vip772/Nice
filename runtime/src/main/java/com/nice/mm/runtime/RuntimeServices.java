package com.nice.mm.runtime;

import com.nice.mm.core.lifecycle.*;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Executable;
import java.util.function.Consumer;

/** One budget domain per host runtime. Business resources must be owned by feature sessions. */
public final class RuntimeServices implements com.nice.mm.core.feature.FeatureResources, AutoCloseable {
    private final SharedTasks tasks = new SharedTasks(2, 32, 128);
    private final ResourceBudget handles = new ResourceBudget(512, 32, 128);
    private final ResourceBudget cacheBytes = new ResourceBudget(8L * 1024 * 1024, 1024 * 1024, 128);
    private final SharedHooks<Executable, Executable> hooks;
    private final XposedInterface api;
    private final Consumer<Throwable> errors;
    private final java.util.Set<Executable> modifying = new java.util.HashSet<>();
    public RuntimeServices(XposedInterface api, Consumer<Throwable> errors) {
        this.api = api;
        this.errors = errors;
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
        AutoCloseable permit;
        try { permit = handles.reserve(feature, 1); }
        catch (RuntimeException rejected) {
            try { handle.close(); } catch (Exception cleanup) { rejected.addSuppressed(cleanup); }
            throw rejected;
        }
        return new AutoCloseable() {
            private boolean closed;
            @Override public synchronized void close() throws Exception {
                if (closed) return;
                closed = true;
                handle.close();
                permit.close();
            }
        };
    }
    public AutoCloseable observe(Executable method, String feature, Consumer<Executable> callback) throws Exception {
        return hooks.subscribe(method, feature, callback);
    }
    /** Reserve before installing; modifying adapters cannot silently overwrite each other. */
    public AutoCloseable modify(Executable method, String feature,
            com.nice.mm.core.feature.FeatureInterceptor callback) throws Exception {
        synchronized (modifying) {
            if (modifying.size() >= 64 || !modifying.add(method))
                throw new java.util.concurrent.RejectedExecutionException("Modification target busy");
        }
        AutoCloseable permit;
        try { permit = handles.reserve(feature, 1); }
        catch (RuntimeException error) { synchronized (modifying) { modifying.remove(method); } throw error; }
        try {
            XposedInterface.HookHandle handle = api.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PASSTHROUGH).intercept(chain -> {
                        Object[] original = chain.getArgs().toArray();
                        Object[] arguments = original.clone();
                        final class Invocation implements com.nice.mm.core.feature.FeatureInvocation {
                            private boolean proceeded;
                            private Object result;
                            private Throwable hostFailure;
                            public Object receiver() { return chain.getThisObject(); }
                            public Object argument(int index) { return arguments[index]; }
                            public int argumentCount() { return arguments.length; }
                            public void argument(int index, Object value) { arguments[index] = value; }
                            public Object proceed() throws Throwable { return proceedWith(receiver(), arguments); }
                            public Object proceedWith(Object receiver, Object[] args) throws Throwable {
                                if (proceeded) throw new IllegalStateException("Invocation already proceeded");
                                proceeded = true;
                                try { result = chain.proceedWith(receiver, args); return result; }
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
                    synchronized (modifying) { modifying.remove(method); }
                    closed = true;
                }
            };
        } catch (Throwable error) {
            permit.close();
            synchronized (modifying) { modifying.remove(method); }
            if (error instanceof Exception exception) throw exception;
            throw new IllegalStateException(error);
        }
    }
    @Override public void close() {
        try { tasks.close(); } finally { hooks.close(); }
    }
}
