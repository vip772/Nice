package com.nice.mm.runtime.features.antirecall;
import com.nice.mm.core.feature.FeatureContext;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
/** Installation-only schema resolution for the verified 3180 host. */
final class RecallAccess {
    private RecallAccess() { }
    static Method method(Class<?> owner, String name, Class<?>... parameters) throws Exception {
        return com.nice.mm.core.host.HostReflection.findMethod(owner, name, parameters);
    }
    static Field field(Class<?> owner, String name) throws Exception {
        return com.nice.mm.core.host.HostReflection.findField(owner, name);
    }
    static Object invoke(Method method, Object receiver, Object... arguments) throws Exception {
        return com.nice.mm.core.host.HostReflection.invoke(method, receiver, arguments);
    }
    static void report(FeatureContext context, Throwable failure) {
        try { context.report(failure); } catch (Throwable ignored) { /* Optional work cannot restore native revocation. */ }
    }
}
