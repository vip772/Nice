package com.nice.mm.runtime;

import com.nice.mm.core.lifecycle.*;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Executable;
import java.util.function.Consumer;

/** One budget domain per host runtime. Business resources must be owned by feature sessions. */
public final class RuntimeServices implements com.nice.mm.core.feature.FeatureResources, AutoCloseable {
    private final SharedTasks tasks = new SharedTasks(2, 32, 128);
    private final ResourceBudget handles = new ResourceBudget(512, 16, 128);
    private final ResourceBudget cacheBytes = new ResourceBudget(8L * 1024 * 1024, 1024 * 1024, 128);
    private final SharedHooks<Executable, Executable> hooks;
    public RuntimeServices(XposedInterface api, Consumer<Throwable> errors) {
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
    @Override public void close() {
        try { tasks.close(); } finally { hooks.close(); }
    }
}