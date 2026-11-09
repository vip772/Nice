package com.nice.mm.runtime.features.antirecall;
import com.nice.mm.core.feature.FeatureContext;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
/** Installation-only schema resolution for the verified 3180 host. */
final class RecallAccess {
    private RecallAccess() { }
    static Method method(Class<?> owner, String name, Class<?>... parameters) throws Exception {
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            try { Method member = current.getDeclaredMethod(name, parameters); member.setAccessible(true); return member; }
            catch (NoSuchMethodException ignored) { /* Walk ancestors once. */ }
        }
        throw new NoSuchMethodException(name);
    }
    static Field field(Class<?> owner, String name) throws Exception {
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            try { Field member = current.getDeclaredField(name); member.setAccessible(true); return member; }
            catch (NoSuchFieldException ignored) { /* Walk ancestors once. */ }
        }
        throw new NoSuchFieldException(name);
    }
    static Object invoke(Method method, Object receiver, Object... arguments) throws Exception {
        try { return method.invoke(receiver, arguments); }
        catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof Exception exception) throw exception;
            if (cause instanceof Error error) throw error;
            throw failure;
        }
    }
    static void report(FeatureContext context, Throwable failure) {
        try { context.report(failure); } catch (Throwable ignored) { /* Optional work cannot restore native revocation. */ }
    }
}
