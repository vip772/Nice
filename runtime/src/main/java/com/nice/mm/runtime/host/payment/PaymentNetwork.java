package com.nice.mm.runtime.host.payment;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostEnvironment;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Profile-bound native queue access. Resolve metadata once; never retain the account queue.
 * The caller owns request deduplication; a thrown host invocation is never retried here.
 */
public final class PaymentNetwork {
    private final FeatureContext context;
    private final Class<?> requestType;
    private final Method queue;
    private final Method send;
    public PaymentNetwork(FeatureContext context, long version, ClassLoader loader) throws Exception {
        HostEnvironment.requireWorker();
        boolean current = com.nice.mm.core.host.versions.HostVersions.uses8080Adapter(version);
        this.context = context;
        requestType = Class.forName(current ? "com.tencent.mm.modelbase.n1" : "com.tencent.mm.modelbase.m1", false, loader);
        Class<?> queueType = Class.forName(current ? "com.tencent.mm.modelbase.s1" : "com.tencent.mm.modelbase.r1", false, loader);
        queue = Class.forName(current ? "zp0.j1" : "gp0.j1", false, loader).getDeclaredMethod("e");
        send = queueType.getDeclaredMethod("h", requestType, int.class);
        if (!Modifier.isStatic(queue.getModifiers()) || queue.getReturnType() != queueType ||
                Modifier.isStatic(send.getModifiers()) || send.getReturnType() != boolean.class)
            throw new NoSuchMethodException("Payment queue signature");
        queue.setAccessible(true);
        send.setAccessible(true);
    }
    public boolean send(Object request) throws Exception {
        return send(request, () -> true);
    }
    /** Recheck operation ownership after queue resolution, immediately before native dispatch. */
    public boolean send(Object request, java.util.function.BooleanSupplier currentOperation) throws Exception {
        HostEnvironment.requireWorker();
        if (!context.isActive() || !currentOperation.getAsBoolean()) return false;
        if (!requestType.isInstance(request)) throw new IllegalArgumentException("Foreign payment request");
        Object current = HostReflection.invoke(queue, null);
        if (current == null || !context.isActive() || !currentOperation.getAsBoolean()) return false;
        return Boolean.TRUE.equals(HostReflection.invoke(send, current, request, 0));
    }
}
