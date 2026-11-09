package com.nice.mm.runtime.platform;

import android.os.Looper;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.ScopedHook;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Verified 8.0.78 PocketMoneyNewXMLListener entry. No retained host service or message. */
public final class LocalSystemMessages {
    private final FeatureContext context;
    private final Method providerGet, entry;
    private final Field provider;
    private final ScopedHook clock, insertion;
    private final Field talkerField, typeField;
    private final Method reserved;

    public LocalSystemMessages(FeatureContext context, ClassLoader loader) throws Exception {
        this.context = context;
        Class<?> owner = Class.forName("xw3.l", false, loader);
        Class<?> providerType = Class.forName("xw3.n", false, loader);
        provider = providerType.getDeclaredField("e");
        providerGet = providerType.getDeclaredMethod("get");
        entry = owner.getDeclaredMethod("a", String.class, String.class, String.class);
        if (entry.getReturnType() != void.class) throw new NoSuchMethodException("System entry descriptor");
        Class<?> message = Class.forName("com.tencent.mm.storage.e9", false, loader);
        talkerField = field(message, "field_talker");
        typeField = field(message, "field_type");
        reserved = method(message, "r1", String.class);
        Method createTime = Class.forName("b41.aa", false, loader)
                .getDeclaredMethod("n", String.class, long.class);
        if (createTime.getReturnType() != long.class) throw new NoSuchMethodException("System time descriptor");
        clock = context.scoped(createTime);
        try {
            insertion = context.scoped(Class.forName("com.tencent.mm.storage.f9", false, loader)
                    .getDeclaredMethod("yb", message));
        } catch (Exception failure) {
            try { clock.close(); } catch (Exception cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
    }

    /** Returns the actual stored msgId, never the pl API's synthetic success value of 1. */
    public long insert(String talker, String content, long time, String identity) throws Exception {
        if (!context.isActive()) return -1;
        if (Looper.myLooper() == Looper.getMainLooper())
            throw new IllegalStateException("Main-thread system insertion");
        if (talker == null || talker.isBlank() || content == null || content.isBlank() || time <= 0)
            throw new IllegalArgumentException("System message arguments");
        Object receiver = invoke(providerGet, provider.get(null));
        if (receiver == null || !entry.getDeclaringClass().isInstance(receiver))
            throw new IllegalStateException("System message service unavailable");
        long[] stored = {-1};
        return clock.call(call -> context.isActive() && talker.equals(call.argument(0)) ? time : call.proceed(),
                () -> insertion.call(call -> {
                    Object message = call.argument(0);
                    if (!context.isActive() || typeField.getInt(message) != 10000 ||
                            !talker.equals(talkerField.get(message))) return call.proceed();
                    invoke(reserved, message, identity);
                    Object result = call.proceed();
                    if (result instanceof Number id) stored[0] = id.longValue();
                    return result;
                }, () -> {
                    if (context.isActive()) invoke(entry, receiver, talker, content, "");
                    return stored[0];
                }));
    }
    private static Method method(Class<?> owner, String name, Class<?>... args) throws Exception {
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            try { Method value = current.getDeclaredMethod(name, args); value.setAccessible(true); return value; }
            catch (NoSuchMethodException ignored) { }
        }
        throw new NoSuchMethodException(name);
    }
    private static Field field(Class<?> owner, String name) throws Exception {
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            try { Field value = current.getDeclaredField(name); value.setAccessible(true); return value; }
            catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(name);
    }
    private static Object invoke(Method method, Object receiver, Object... args) throws Exception {
        try { return method.invoke(receiver, args); }
        catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof Exception exception) throw exception;
            if (failure.getCause() instanceof Error error) throw error;
            throw failure;
        }
    }
}
