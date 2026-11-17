package com.nice.mm.runtime.host.sns;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostNotReadyException;
import com.nice.mm.core.host.HostReflection;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Publishes the native Improve UPDATE after a successful caption write, on the owned worker. */
public final class SnsImproveUpdates {
    private final FeatureContext context;
    private final Class<?> liveDatabase, improveStorage;
    private final Field companion, update;
    private final Method live, storage, database, publish, account;
    private final String initialAccount;

    public SnsImproveUpdates(FeatureContext context, ClassLoader loader) throws Exception {
        this.context = context;
        Class<?> base = Class.forName("jp0.k", false, loader);
        Class<?> factory = Class.forName("jp0.i", false, loader);
        liveDatabase = Class.forName("lk4.h", false, loader);
        improveStorage = Class.forName("lk4.g", false, loader);
        Class<?> event = Class.forName("tf5.b", false, loader);
        companion = HostReflection.findField(base, "h");
        update = HostReflection.findField(event, "d");
        live = HostReflection.findMethod(factory, "a", Class.class);
        storage = HostReflection.findMethod(base, "G7", Class.class);
        database = HostReflection.findMethod(base, "z5");
        publish = HostReflection.findMethod(improveStorage, "Z7", long.class, event);
        account = HostReflection.findMethod(Class.forName("b41.y1", false, loader), "u");
        if (!base.isAssignableFrom(liveDatabase) || companion.getType() != factory ||
                !Modifier.isStatic(companion.getModifiers()) || update.getType() != event ||
                !Modifier.isStatic(update.getModifiers()) || Modifier.isStatic(live.getModifiers()) ||
                Modifier.isStatic(storage.getModifiers()) || Modifier.isStatic(database.getModifiers()) ||
                Modifier.isStatic(publish.getModifiers()) || publish.getReturnType() != boolean.class ||
                !live.getReturnType().getName().equals("androidx.lifecycle.c1") ||
                !storage.getReturnType().getName().equals("com.tencent.mm.sdk.storage.mvvm.MvvmStorage") ||
                !database.getReturnType().getName().equals("qf5.k0") ||
                account.getReturnType() != String.class || !Modifier.isStatic(account.getModifiers()))
            throw new NoSuchMethodException("SNS Improve update contract");
        initialAccount = (String) HostReflection.invoke(account, null);
        if (initialAccount == null || initialAccount.isBlank()) throw new HostNotReadyException();
    }

    public void publish(long id, Object expectedDatabase) throws Exception {
        if (id == 0 || !context.isActive()) return;
        if (!sameAccount()) return;
        Object owner = HostReflection.invoke(live, companion.get(null), liveDatabase);
        // SnsCore$23 binds jp0.k.g to p4.kj(), the same p2 wrapped by f2.d.
        if (!liveDatabase.isInstance(owner) || expectedDatabase == null ||
                HostReflection.invoke(database, owner) != expectedDatabase) {
            context.requestReinstallation();
            return;
        }
        Object target = HostReflection.invoke(storage, owner, improveStorage);
        if (!improveStorage.isInstance(target)) throw new HostNotReadyException();
        if (context.isActive() && sameAccount() &&
                HostReflection.invoke(database, owner) == expectedDatabase)
            HostReflection.invoke(publish, target, id, update.get(null));
    }

    private boolean sameAccount() throws Exception {
        if (initialAccount.equals(HostReflection.invoke(account, null))) return true;
        context.requestReinstallation();
        return false;
    }
}
