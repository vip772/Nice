package com.nice.mm.runtime.host.payment;

import android.os.Handler;
import android.os.Looper;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.KeyedCallbacks;
import com.nice.mm.core.lifecycle.ResourceBudget;

/** Host-main scheduling adapter; no private thread, polling, or retained page references. */
public final class PaymentMainQueue implements AutoCloseable {
    // Shared across generations: a running old callback continues to occupy this budget.
    private static final ResourceBudget BUDGET = new ResourceBudget(256, 128, 8);
    // 64 reply chains plus one main callback handing off its next stage before it returns.
    private static final ResourceBudget GROUP_MONITOR_BUDGET = new ResourceBudget(
            java.util.Map.of("group_leave_monitor", 65L));
    private final KeyedCallbacks callbacks;
    private PaymentMainQueue(FeatureContext context) {
        Handler handler = new Handler(Looper.getMainLooper());
        callbacks = new KeyedCallbacks(new KeyedCallbacks.Dispatcher() {
            @Override public boolean enqueue(Runnable callback, long delayMillis) {
                return handler.postDelayed(callback, delayMillis);
            }
            @Override public void remove(Runnable callback) { handler.removeCallbacks(callback); }
        }, context.id().equals("group_leave_monitor") ? GROUP_MONITOR_BUDGET : BUDGET,
                context.id(), context.id().equals("group_leave_monitor") ? 65 : 128, context::isActive, context::report);
    }
    public static PaymentMainQueue open(FeatureContext context) throws Exception {
        PaymentMainQueue queue = new PaymentMainQueue(context);
        context.own(queue);
        return queue;
    }
    public boolean post(String key, long delayMillis, Runnable action) {
        return callbacks.post(key, delayMillis, action);
    }
    public void cancel(String key) { callbacks.cancel(key); }
    public int pendingCount() { return callbacks.pendingCount(); }
    public boolean isClosed() { return callbacks.isClosed(); }
    @Override public void close() { callbacks.close(); }
}
