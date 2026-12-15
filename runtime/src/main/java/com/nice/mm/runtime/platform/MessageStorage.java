package com.nice.mm.runtime.platform;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.host.HostProfile;
import java.lang.reflect.Method;
/** Registered interface lookup. Does not retain service or storage instances. */
public final class MessageStorage {
    private final Class<?> contract, implementation;
    private final Method getter, storage;
    public MessageStorage(ClassLoader loader) throws Exception {
        this(loader, HostProfile.V8078_3180);
    }
    public MessageStorage(ClassLoader loader, HostProfile profile) throws Exception {
        boolean modern = switch (profile) {
            case V8078_3180 -> false;
            case V8080_3220 -> true;
            default -> throw new UnsupportedOperationException("Message storage profile unsupported");
        };
        contract = Class.forName(modern ? "gp3.c4" : "tn3.c4", false, loader);
        implementation = Class.forName("com.tencent.mm.plugin.messenger.foundation.h2", false, loader);
        getter = HostReflection.findMethod(Class.forName(modern ? "zp0.j1" : "gp0.j1", false, loader), "v", Class.class);
        storage = HostReflection.findMethod(implementation, modern ? "Oj" : "lj");
        if (!contract.isInterface() || !contract.isAssignableFrom(implementation)
                || !java.lang.reflect.Modifier.isStatic(getter.getModifiers())
                || !getter.getReturnType().getName().equals(modern ? "eq0.a" : "lp0.a")
                || java.lang.reflect.Modifier.isStatic(storage.getModifiers())
                || !storage.getReturnType().getName().equals(modern ? "com.tencent.mm.storage.g9" : "com.tencent.mm.storage.f9"))
            throw new NoSuchMethodException("Message storage profile contract");
    }
    MessageStorage(Class<?> contract, Class<?> implementation, Method getter) throws Exception {
        if (!contract.isInterface() || !contract.isAssignableFrom(implementation))
            throw new NoSuchMethodException("Message service contract");
        this.contract = contract; this.implementation = implementation; this.getter = getter;
        storage = HostReflection.findMethod(implementation, "lj");
    }
    public Object get() throws Exception {
        Object receiver = HostReflection.invoke(getter, null, contract);
        if (!implementation.isInstance(receiver)) throw new IllegalStateException("Message service unavailable");
        Object result = HostReflection.invoke(storage, receiver);
        if (result == null) throw new IllegalStateException("Message storage unavailable");
        return result;
    }
}
