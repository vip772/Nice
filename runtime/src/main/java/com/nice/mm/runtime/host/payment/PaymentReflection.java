package com.nice.mm.runtime.host.payment;

import com.nice.mm.core.host.HostReflection;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Stateless payment reflection. No global member cache or retained host receivers. */
public final class PaymentReflection {
    private PaymentReflection() { }
    public static Class<?> loadClass(String name, ClassLoader loader) throws ClassNotFoundException {
        return Class.forName(name, false, loader);
    }
    public static Field[] declaredFields(Class<?> owner) { return owner.getDeclaredFields(); }
    public static Method[] declaredMethods(Class<?> owner) { return owner.getDeclaredMethods(); }
    public static Method findMethod(Class<?> owner, String name, Class<?>... parameters) throws NoSuchMethodException {
        return HostReflection.findMethod(owner, name, parameters);
    }
    public static Method findDeclaredMethod(Class<?> owner, String name, Class<?>... parameters) throws NoSuchMethodException {
        Method method = owner.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }
    public static Object readField(Object receiver, String name) {
        if (receiver == null) return null;
        try { return readField(HostReflection.findField(receiver.getClass(), name), receiver); }
        catch (ReflectiveOperationException ignored) { return null; }
    }
    public static Object readField(Field field, Object receiver) throws IllegalAccessException {
        field.setAccessible(true);
        return field.get(receiver);
    }
    public static Object invoke(Method method, Object receiver, Object... arguments) throws Exception {
        return HostReflection.invoke(method, receiver, arguments);
    }
    public static Object invokeMethod(Object receiver, String name, Object... arguments) throws Exception {
        return invoke(compatibleMethod(receiver.getClass(), name, false, arguments), receiver, arguments);
    }
    public static Object invokeStaticMethod(Class<?> owner, String name, Object... arguments) throws Exception {
        return invoke(compatibleMethod(owner, name, true, arguments), null, arguments);
    }
    private static Method compatibleMethod(Class<?> owner, String name, boolean isStatic, Object[] arguments) throws NoSuchMethodException {
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            Method selected = null;
            for (Method method : current.getDeclaredMethods()) {
                if (!method.getName().equals(name) || Modifier.isStatic(method.getModifiers()) != isStatic || !matches(method.getParameterTypes(), arguments)) continue;
                if (selected != null) throw new NoSuchMethodException("Ambiguous payment method");
                selected = method;
            }
            if (selected != null) { selected.setAccessible(true); return selected; }
        }
        throw new NoSuchMethodException(name);
    }
    public static Object newInstance(Constructor<?> constructor, Object... arguments) throws Exception {
        constructor.setAccessible(true);
        try { return constructor.newInstance(arguments); }
        catch (java.lang.reflect.InvocationTargetException failure) {
            if (failure.getCause() instanceof Exception exception) throw exception;
            if (failure.getCause() instanceof Error error) throw error;
            throw failure;
        }
    }
    public static Object newInstanceByArgs(Class<?> owner, Object... arguments) throws Exception {
        Constructor<?> selected = null;
        for (Constructor<?> constructor : owner.getDeclaredConstructors()) {
            if (!matches(constructor.getParameterTypes(), arguments)) continue;
            if (selected != null) throw new NoSuchMethodException("Ambiguous payment constructor");
            selected = constructor;
        }
        if (selected == null) throw new NoSuchMethodException("Payment constructor unavailable");
        return newInstance(selected, arguments);
    }
    private static boolean matches(Class<?>[] types, Object[] arguments) {
        if (types.length != arguments.length) return false;
        for (int i = 0; i < types.length; i++) {
            if (arguments[i] == null) { if (types[i].isPrimitive()) return false; continue; }
            Class<?> type = types[i];
            if (type.isPrimitive()) type = type == int.class ? Integer.class : type == long.class ? Long.class : type == boolean.class ? Boolean.class : type == byte.class ? Byte.class : type == short.class ? Short.class : type == char.class ? Character.class : type == float.class ? Float.class : Double.class;
            if (!type.isInstance(arguments[i])) return false;
        }
        return true;
    }
}
