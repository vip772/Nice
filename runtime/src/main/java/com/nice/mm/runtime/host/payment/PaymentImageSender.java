package com.nice.mm.runtime.host.payment;

import android.content.Context;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostEnvironment;
import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.function.BooleanSupplier;

/** 3180 SendMsgMgr short image entry. Uses the current host service for each send. */
public final class PaymentImageSender {
    private final FeatureContext owner;
    private final Context application;
    private final Class<?> serviceType;
    private final Method service, send;
    public PaymentImageSender(FeatureContext owner, Context context, long version, ClassLoader loader) throws Exception {
        HostEnvironment.requireWorker();
        boolean current = com.nice.mm.core.host.versions.HostVersions.uses8080Adapter(version);
        this.owner = owner;
        Context app = context.getApplicationContext();
        application = app == null ? context : app;
        serviceType = Class.forName(current ? "ep3.c1" : "rn3.a1", false, loader);
        service = Class.forName(current ? "fi5.n0" : "ph5.n0", false, loader).getDeclaredMethod("c", Class.class);
        send = Class.forName(current ? "lt5.d5" : "qs5.v5", false, loader).getDeclaredMethod(current ? "Mj" : "ij", Context.class,
                String.class, String.class, int.class, String.class, String.class,
                Class.forName(current ? "w41.l7" : "b41.k7", false, loader));
        if (!Modifier.isStatic(service.getModifiers()) || Modifier.isStatic(send.getModifiers())
                || send.getReturnType() != void.class) throw new NoSuchMethodException("Payment image signature");
        service.setAccessible(true); send.setAccessible(true);
    }
    public boolean send(String talker, String path) throws Exception {
        return send(talker, path, () -> true);
    }
    /** Operation ownership is checked again after service resolution, immediately before native dispatch. */
    public boolean send(String talker, String path, BooleanSupplier currentOperation) throws Exception {
        HostEnvironment.requireWorker();
        if (currentOperation == null) throw new IllegalArgumentException("Payment image operation guard");
        if (!owner.isActive() || !currentOperation.getAsBoolean()) return false;
        if (talker == null || talker.isEmpty() || talker.length() > 512
                || path == null || path.length() > 4096) throw new IllegalArgumentException("Payment image capacity");
        File file = new File(path);
        if (!file.isFile() || !file.canRead() || file.length() <= 0 || file.length() > 32L * 1024 * 1024) return false;
        Object current = HostReflection.invoke(service, null, serviceType);
        if (!send.getDeclaringClass().isInstance(current) || !owner.isActive() || !currentOperation.getAsBoolean()) return false;
        HostReflection.invoke(send, current, application, talker, file.getAbsolutePath(), 0, "", "", null);
        return true;
    }
}
