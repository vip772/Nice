package com.nice.mm.runtime.host.payment;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.lifecycle.ResourceScope;
import java.lang.reflect.Executable;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

/** Payment component ownership. Native hooks remain owned by the enclosing feature generation. */
public final class PaymentResources implements com.nice.mm.core.lifecycle.DeferredCleanup {
    private final FeatureContext context;
    private final boolean diagnosticsEnabled;
    private final PaymentMainQueue queue;
    private final ResourceScope releases;
    private record HookKey(Executable method, int phase) { }
    private static final com.nice.mm.core.lifecycle.ResourceBudget GLOBAL_HOOKS =
            new com.nice.mm.core.lifecycle.ResourceBudget(96, 48, 8);
    private final Set<HookKey> installed = new HashSet<>();
    private final com.nice.mm.core.feature.PaymentHookRegistry hooks;
    private volatile boolean closed;
    public PaymentResources(FeatureContext context, com.nice.mm.core.feature.PaymentHookRegistry hooks) throws Exception {
        this.hooks = hooks;
        this.context = context;
        diagnosticsEnabled = Boolean.TRUE.equals(context.setting(
                com.nice.mm.core.feature.AutoRedPacketSettings.BY_SOURCE_KEY.get("hb_log_enable")));
        releases = new ResourceScope(128, context::report, true);
        queue = PaymentMainQueue.open(context);
        context.own(this);
    }
    /** Preserve the original type/site. HostRuntime emits only sanitized classes and module frames,
     * never exception messages, payment data or a full host stack. */
    public void reportStage(Throwable failure) {
        if (diagnosticsEnabled) context.report(java.util.Objects.requireNonNull(failure));
    }
    public void report(Throwable error) { context.report(error); }
    public boolean isClosed() { return closed || !context.isActive(); }
    public void before(Executable method, Consumer<FeatureInvocation> callback) throws Exception {
        hook(method, 0, callback);
    }
    public void after(Executable method, Consumer<FeatureInvocation> callback) throws Exception {
        hook(method, 1, callback);
    }
    public void failed(Executable method, Consumer<FeatureInvocation> callback) throws Exception {
        hook(method, 2, callback);
    }
    private void hook(Executable method, int phase, Consumer<FeatureInvocation> callback) throws Exception {
        try {
            hookLocked(method, phase, callback);
        } catch (Exception | Error failure) {
            hooks.invalidateInstallation();
            throw failure;
        }
    }
    private void hookLocked(Executable method, int phase, Consumer<FeatureInvocation> callback) throws Exception {
        HookKey key = new HookKey(method, phase);
        synchronized (this) {
            if (isClosed()) throw new IllegalStateException("Payment component closed");
            if (installed.contains(key)) return;
            if (installed.size() >= 32) throw new java.util.concurrent.RejectedExecutionException("Payment hook capacity exceeded");
            installed.add(key);
        }
        releases.acquire(() -> {
            AutoCloseable permit = GLOBAL_HOOKS.reserve(context.id(), 1);
            AutoCloseable subscription;
            try {
                Consumer<FeatureInvocation> guarded = call -> { if (!isClosed()) callback.accept(call); };
                subscription = phase == 2 ? hooks.subscribeFailure(method, guarded)
                        : hooks.subscribe(method, phase == 1, guarded);
            } catch (Exception | Error failure) {
                try { permit.close(); } catch (Exception ignored) { }
                throw failure;
            }
            return () -> { subscription.close(); permit.close(); };
        });
    }
    public boolean post(String key, long delayMillis, Runnable callback) {
        return !isClosed() && queue.post(key, delayMillis, () -> { if (!isClosed()) callback.run(); });
    }
    public void cancel(String key) { queue.cancel(key); }
    public void register(Runnable release) {
        if (!releases.own(release::run)) throw new IllegalStateException("Payment cleanup capacity exceeded");
    }
    @Override public synchronized boolean cleanupComplete() { return releases.size() == 0; }
    @Override public void close() {
        synchronized (this) { closed = true; installed.clear(); }
        try { queue.close(); } finally { releases.close(); }
    }
    /** Only callers that actually need all arguments allocate a short-lived snapshot. */
    public static Object[] arguments(FeatureInvocation call) {
        Object[] values = new Object[call.argumentCount()];
        for (int i = 0; i < values.length; i++) values[i] = call.argument(i);
        return values;
    }
}
