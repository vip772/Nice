package com.nice.mm.runtime.platform;
import com.nice.mm.core.host.HostReflection;
import java.lang.reflect.Method;
/** Registered interface lookup. Does not retain service or storage instances. */
public final class MessageStorage {
    private final Class<?> contract, implementation;
    private final Method getter, storage;
    public MessageStorage(ClassLoader loader) throws Exception {
        this(Class.forName("tn3.c4", false, loader),
                Class.forName("com.tencent.mm.plugin.messenger.foundation.h2", false, loader),
                HostReflection.findMethod(Class.forName("gp0.j1", false, loader), "v", Class.class));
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
