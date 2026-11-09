package com.nice.mm.core.host;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.BudgetCache;
import java.lang.reflect.*;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.RejectedExecutionException;
/** Generation-local metadata only; never retains host receiver objects. */
public final class HostReflection {
    private record Key(Class<?> owner, String name, List<Class<?>> parameters, boolean field) { }
    private final ClassLoader loader;
    private final FeatureContext context;
    private final BudgetCache<Key, AccessibleObject> members;
    public HostReflection(FeatureContext context, ClassLoader loader) {
        this.context = Objects.requireNonNull(context);
        this.loader = Objects.requireNonNull(loader);
        members = context.cache();
    }
    private void active() { if (!context.isActive()) throw new RejectedExecutionException("Closed host access"); }
    public Class<?> type(String name) throws ClassNotFoundException { active(); return Class.forName(name, false, loader); }
    public Method method(Class<?> owner, String name, Class<?>... parameters) throws Exception {
        active();
        Key key = new Key(owner, name, List.of(parameters), false);
        synchronized (members) {
            AccessibleObject cached = members.get(key);
            if (cached instanceof Method found) return found;
            Method found = findMethod(owner, name, parameters);
            members.put(key, found, 512L + name.length() * 2L + parameters.length * 32L);
            return found;
        }
    }
    public Field field(Class<?> owner, String name) throws Exception {
        active();
        Key key = new Key(owner, name, List.of(), true);
        synchronized (members) {
            AccessibleObject cached = members.get(key);
            if (cached instanceof Field found) return found;
            Field found = findField(owner, name);
            members.put(key, found, 512L + name.length() * 2L);
            return found;
        }
    }
    public static Method findMethod(Class<?> owner, String name, Class<?>... parameters) throws NoSuchMethodException {
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            try { Method found = current.getDeclaredMethod(name, parameters); found.setAccessible(true); return found; }
            catch (NoSuchMethodException ignored) { /* Search ancestors on miss. */ }
        }
        throw new NoSuchMethodException(name);
    }
    public static Field findField(Class<?> owner, String name) throws NoSuchFieldException {
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            try { Field found = current.getDeclaredField(name); found.setAccessible(true); return found; }
            catch (NoSuchFieldException ignored) { /* Search ancestors on miss. */ }
        }
        throw new NoSuchFieldException(name);
    }
    public Object get(Object receiver, String name) throws Exception { return field(receiver.getClass(), name).get(receiver); }
    public Object call(Object receiver, String name) throws Exception { return invoke(method(receiver.getClass(), name), receiver); }
    public Object call(Object receiver, String name, Class<?> parameter, Object value) throws Exception {
        return invoke(method(receiver.getClass(), name, parameter), receiver, value);
    }
    /** Never retries an operation after a host exception. */
    public static Object invoke(Method method, Object receiver, Object... arguments) throws Exception {
        try { return method.invoke(receiver, arguments); }
        catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof Exception exception) throw exception;
            if (cause instanceof Error error) throw error;
            throw failure;
        }
    }
}
