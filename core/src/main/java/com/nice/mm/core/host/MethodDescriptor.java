package com.nice.mm.core.host;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
/** Native-independent JVM descriptor. Parsing never initializes host classes. */
public final class MethodDescriptor {
    private MethodDescriptor() { }
    public static Method resolve(String descriptor, ClassLoader loader) throws Exception {
        if (descriptor == null || descriptor.length() > 4096) throw new IllegalArgumentException("Descriptor size");
        int separator = descriptor.indexOf("->");
        int open = descriptor.indexOf('(', separator);
        int close = descriptor.indexOf(')', open);
        if (separator < 2 || open <= separator + 2 || close < open || !descriptor.startsWith("L") ||
                descriptor.charAt(separator - 1) != ';') throw new IllegalArgumentException("Method descriptor");
        Class<?> owner = Class.forName(descriptor.substring(1, separator - 1).replace('/', '.'), false, loader);
        List<Class<?>> parameters = new ArrayList<>();
        int[] offset = {open + 1};
        while (offset[0] < close) {
            if (parameters.size() >= 32) throw new IllegalArgumentException("Parameter budget");
            parameters.add(type(descriptor, offset, loader));
        }
        if (offset[0] != close) throw new IllegalArgumentException("Parameter descriptor");
        offset[0]++;
        Class<?> returns = type(descriptor, offset, loader);
        if (offset[0] != descriptor.length()) throw new IllegalArgumentException("Trailing descriptor");
        Method method = owner.getDeclaredMethod(descriptor.substring(separator + 2, open), parameters.toArray(Class<?>[]::new));
        if (method.getReturnType() != returns) throw new NoSuchMethodException("Return descriptor");
        method.setAccessible(true);
        return method;
    }
    private static Class<?> type(String descriptor, int[] offset, ClassLoader loader) throws ClassNotFoundException {
        int start = offset[0];
        if (start >= descriptor.length()) throw new IllegalArgumentException("Missing type");
        char kind = descriptor.charAt(offset[0]++);
        if (kind == 'L') {
            int end = descriptor.indexOf(';', offset[0]);
            if (end < 0) throw new IllegalArgumentException("Object type");
            offset[0] = end + 1;
            return Class.forName(descriptor.substring(start + 1, end).replace('/', '.'), false, loader);
        }
        if (kind == '[') {
            while (offset[0] < descriptor.length() && descriptor.charAt(offset[0]) == '[') offset[0]++;
            type(descriptor, offset, loader);
            return Class.forName(descriptor.substring(start, offset[0]).replace('/', '.'), false, loader);
        }
        return switch (kind) {
            case 'V' -> void.class; case 'Z' -> boolean.class; case 'B' -> byte.class;
            case 'C' -> char.class; case 'S' -> short.class; case 'I' -> int.class;
            case 'J' -> long.class; case 'F' -> float.class; case 'D' -> double.class;
            default -> throw new IllegalArgumentException("Primitive type");
        };
    }
    public static boolean matches(Method method, DexQuery query) {
        if ((!query.owner().isEmpty() && !method.getDeclaringClass().getName().equals(query.owner())) ||
                (!"*".equals(query.returns()) && !method.getReturnType().getName().equals(query.returns())) ||
                (method.getModifiers() & query.modifiers()) != query.modifiers() ||
                (!query.anyParameters() && method.getParameterCount() != query.parameters().size())) return false;
        Class<?>[] types = method.getParameterTypes();
        if (!query.anyParameters())
            for (int i = 0; i < types.length; i++) if (!types[i].getName().equals(query.parameters().get(i))) return false;
        if (Modifier.isAbstract(method.getModifiers())) return false;
        Class<?> declaring = method.getDeclaringClass();
        if (query.fieldCount() >= 0 && declaring.getDeclaredFields().length != query.fieldCount()) return false;
        if (query.interfaceCount() >= 0 && declaring.getInterfaces().length != query.interfaceCount()) return false;
        var interfaces = java.util.Arrays.stream(declaring.getInterfaces()).map(Class::getName).toList();
        if (!interfaces.containsAll(query.interfaces())) return false;
        var fields = new ArrayList<String>();
        for (var field : declaring.getDeclaredFields()) fields.add(field.getType().getName());
        for (String required : query.fieldTypes()) if (!fields.remove(required)) return false;
        return true;
    }
}
