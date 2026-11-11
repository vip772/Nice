package com.nice.mm.runtime.host.payment;

import com.nice.mm.core.feature.FeatureContext;
import java.util.concurrent.atomic.AtomicLong;

/** Small component facade over the shared, generation-owned main queue. */
public final class PaymentComponentQueue implements AutoCloseable {
    private final PaymentMainQueue queue;
    private final AtomicLong sequence = new AtomicLong();
    public PaymentComponentQueue(FeatureContext context) throws Exception { queue = PaymentMainQueue.open(context); }
    public boolean post(Runnable work) { return postDelayed(work, 0); }
    public boolean postDelayed(Runnable work, long delay) {
        return queue.post("component:" + sequence.incrementAndGet(), delay, work);
    }
    public void removeCallbacksAndMessages(Object unused) { queue.close(); }
    @Override public void close() { queue.close(); }
}