package com.nice.mm.runtime.features.mention;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.BudgetCache;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.InvocationTargetException;
import java.util.Arrays;

/** Small, generation-owned reflection schema. Never caches host receiver objects. */
final class HostAccess {
    private final ClassLoader loader;
    private final BudgetCache<String, Object> members;
    private final FeatureContext context;
    HostAccess(FeatureContext context, ClassLoader loader) {
        this.context = context;
        this.loader = loader;
        members = context.cache();
    }
    Class<?> type(String name) throws ClassNotFoundException { return Class.forName(name, false, loader); }
    Method method(Class<?> owner, String name, Class<?>... parameters) throws Exception {
        String key = owner.getName() + "#" + name + Arrays.toString(parameters);
        Object cached = members.get(key);
        if (cached instanceof Method found) return found;
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            try {
                Method found = current.getDeclaredMethod(name, parameters);
                found.setAccessible(true);
                retain(key, found);
                return found;
            } catch (NoSuchMethodException ignored) { /* Search ancestors once. */ }
        }
        throw new NoSuchMethodException(owner.getName() + "." + name);
    }
    Field field(Class<?> owner, String name) throws Exception {
        String key = owner.getName() + "#" + name;
        Object cached = members.get(key);
        if (cached instanceof Field found) return found;
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            try {
                Field found = current.getDeclaredField(name);
                found.setAccessible(true);
                retain(key, found);
                return found;
            } catch (NoSuchFieldException ignored) { /* Search ancestors once. */ }
        }
        throw new NoSuchFieldException(owner.getName() + "." + name);
    }
    private void retain(String key, Object member) {
        try { members.put(key, member, 512); }
        catch (java.util.concurrent.RejectedExecutionException full) { throw full; }
        catch (Exception failure) { context.report(failure); }
    }
    Object get(Object receiver, String name) throws Exception { return field(receiver.getClass(), name).get(receiver); }
    Object call(Object receiver, String name) throws Exception {
        return invoke(method(receiver.getClass(), name), receiver);
    }
    Object call(Object receiver, String name, Class<?> parameter, Object value) throws Exception {
        return invoke(method(receiver.getClass(), name, parameter), receiver, value);
    }
    static Object invoke(Method method, Object receiver, Object... args) throws Exception {
        try { return method.invoke(receiver, args); }
        catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof Exception exception) throw exception;
            if (cause instanceof Error error) throw error;
            throw failure;
        }
    }
}
