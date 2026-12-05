package fixture;

import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;

/** Explicit native API102 dispatch double: production RuntimeServices still owns every hook. */
public final class DensityHooks {
    public interface Body { Object run(Object[] arguments) throws Throwable; }
    public static final Map<Executable, XposedInterface.Hooker> hooks = new LinkedHashMap<>();
    public static int install, failAt, nativeCalls, failedCalls;
    public static boolean failUnhook;
    public static Executable failTarget;
    public static final RuntimeException HOST_FAILURE = new RuntimeException("host sentinel");
    private static Object proxy(Class<?> type, InvocationHandler handler) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }
    public static XposedInterface api() {
        return (XposedInterface) proxy(XposedInterface.class, (self, method, args) -> {
            if (!method.getName().equals("hook")) throw new UnsupportedOperationException(method.getName());
            Executable target = (Executable) args[0];
            return proxy(XposedInterface.HookBuilder.class, (builder, operation, values) -> {
                if (!operation.getName().equals("intercept")) return builder;
                if (++install == failAt) throw new IllegalStateException("install sentinel");
                if (hooks.putIfAbsent(target, (XposedInterface.Hooker) values[0]) != null)
                    throw new AssertionError("duplicate native hook");
                return proxy(XposedInterface.HookHandle.class, (handle, event, ignored) -> {
                    if (event.getName().equals("unhook")) {
                        if (failUnhook) throw new IllegalStateException("unhook sentinel");
                        hooks.remove(target);
                    }
                    return event.getName().equals("getExecutable") ? target : null;
                });
            });
        });
    }
    public static Object invoke(XposedInterface.Hooker hook, Executable target, Object receiver,
                                Object[] arguments, Body body) throws Throwable {
        XposedInterface.Chain chain = (XposedInterface.Chain) proxy(XposedInterface.Chain.class, (self, method, values) -> {
            return switch (method.getName()) {
                case "getThisObject" -> receiver;
                case "getArgs" -> Arrays.asList(arguments);
                case "getExecutable" -> target;
                case "proceed", "proceedWith" -> {
                    nativeCalls++;
                    if (target.equals(failTarget)) { failedCalls++; throw HOST_FAILURE; }
                    Object[] actual = values == null || values.length == 0 ? arguments : (Object[]) values[values.length - 1];
                    yield body.run(actual);
                }
                default -> throw new UnsupportedOperationException(method.getName());
            };
        });
        return hook.intercept(chain);
    }
    public static Object call(Class<?> type, String name, Object receiver, Class<?>[] parameters,
                              Object[] arguments, Body body) {
        try {
            Method method = type.getDeclaredMethod(name, parameters);
            XposedInterface.Hooker hook = hooks.get(method);
            if (hook != null) return invoke(hook, method, receiver, arguments, body);
            nativeCalls++;
            if (method.equals(failTarget)) { failedCalls++; throw HOST_FAILURE; }
            return body.run(arguments);
        } catch (Throwable error) { throw raise(error); }
    }
    public static void callVoid(Class<?> type, String name, Object receiver, Class<?>[] parameters,
                                Object[] arguments, Body body) { call(type, name, receiver, parameters, arguments, body); }
    @SuppressWarnings("unchecked")
    public static <E extends Throwable> RuntimeException raise(Throwable failure) throws E { throw (E) failure; }
}
