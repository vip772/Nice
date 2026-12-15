package com.nice.mm.runtime.host.payment;
import com.nice.mm.runtime.host.HostEnvironment;
import java.lang.reflect.Field;
/** Reviewed per-build AddMsg metadata. No retained receiver or callback member lookup. */
public final class PaymentMessagePayload {
    private final Class<?> payloadType;
    private final Class<?> wrapperType;
    private final Class<?> stringType;
    private final Field wrapped;
    private final Field from;
    private final Field to;
    private final Field content;
    private final Field value;
    private final Field createTime;
    private final java.util.List<java.lang.reflect.Method> entryPoints;
    public PaymentMessagePayload(long version, ClassLoader loader) throws Exception {
        HostEnvironment.requireWorker();
        boolean current = com.nice.mm.core.host.versions.HostVersions.uses8080Adapter(version);
        payloadType = Class.forName(current ? "gd5.k4" : "pc5.k4", false, loader);
        wrapperType = Class.forName("com.tencent.mm.modelbase.p0", false, loader);
        stringType = Class.forName(current ? "gd5.q26" : "pc5.q16", false, loader);
        wrapped = field(wrapperType, "a", payloadType);
        from = field(payloadType, "e", stringType);
        to = field(payloadType, "f", stringType);
        content = field(payloadType, "h", stringType);
        value = field(stringType, "d", String.class);
        // Both AddMsg builds compare k4.o seconds * 1000 to getCreateTime(); m is image status.
        createTime = field(payloadType, "o", int.class);
        Class<?> owner = Class.forName("com.tencent.mm.plugin.messenger.foundation.a2", false, loader);
        Class<?> sync = Class.forName(current ? "gd5.e55" : "pc5.p35", false, loader);
        Class<?> callback = Class.forName(current ? "gp3.e5" : "tn3.e5", false, loader);
        java.lang.reflect.Method wrappedEntry = owner.getDeclaredMethod("b", wrapperType, sync, callback);
        java.lang.reflect.Method directEntry = owner.getDeclaredMethod("c", payloadType, Object.class, int.class, sync, callback);
        if (!java.lang.reflect.Modifier.isStatic(wrappedEntry.getModifiers()) ||
                wrappedEntry.getReturnType() != Class.forName("com.tencent.mm.modelbase.q0", false, loader) ||
                java.lang.reflect.Modifier.isStatic(directEntry.getModifiers()) || directEntry.getReturnType() != void.class)
            throw new NoSuchMethodException("Payment message entry signature");
        wrappedEntry.setAccessible(true);
        directEntry.setAccessible(true);
        entryPoints = java.util.List.of(wrappedEntry, directEntry);
    }
    public java.util.List<java.lang.reflect.Method> entryPoints() { return entryPoints; }
    /** The wrapped AddMsg method returns the persisted q0 row; direct c() delegates to it. */
    public java.lang.reflect.Method resultEntryPoint() { return entryPoints.get(0); }

    private static Field field(Class<?> owner, String name, Class<?> type) throws Exception {
        Field field = owner.getDeclaredField(name);
        if (field.getType() != type || java.lang.reflect.Modifier.isStatic(field.getModifiers()))
            throw new NoSuchFieldException("Payment message signature");
        field.setAccessible(true);
        return field;
    }
    public boolean accepts(Class<?> type) { return type == payloadType || type == wrapperType; }
    /** Returns a callback-local payload; callers must not retain it. */
    public Object unwrap(Object message) throws IllegalAccessException {
        if (message == null) return null;
        if (wrapperType.isInstance(message)) message = wrapped.get(message);
        return payloadType.isInstance(message) ? message : null;
    }
    private String text(Field field, Object payload) throws IllegalAccessException {
        if (!payloadType.isInstance(payload)) return null;
        Object nested = field.get(payload);
        return nested == null ? null : (String) value.get(nested);
    }
    public String content(Object payload) throws IllegalAccessException { return text(content, payload); }
    public long createTime(Object payload) throws IllegalAccessException { return Integer.toUnsignedLong(createTime.getInt(payload)); }
    public String from(Object payload) throws IllegalAccessException { return text(from, payload); }
    public String to(Object payload) throws IllegalAccessException { return text(to, payload); }
}
