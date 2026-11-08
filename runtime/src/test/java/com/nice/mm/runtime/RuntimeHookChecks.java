package com.nice.mm.runtime;

import com.nice.mm.runtime.RuntimeServices;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.*;

public class RuntimeHookChecks {
    static final Map<Executable, XposedInterface.Hooker> hooks = new HashMap<>();
    static boolean failInstall;
    static int errors;
    public static int target(int value) { return value + 1; }
    interface Action { Object run() throws Throwable; }
    static void check(boolean value) { if (!value) throw new AssertionError(); }
    static Object proxy(Class<?> type, InvocationHandler handler) { return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler); }
    static XposedInterface api() {
        return (XposedInterface) proxy(XposedInterface.class, (self, method, args) -> {
            if (!method.getName().equals("hook")) throw new UnsupportedOperationException();
            Executable executable = (Executable) args[0];
            return proxy(XposedInterface.HookBuilder.class, (builder, operation, values) -> {
                if (!operation.getName().equals("intercept")) return builder;
                if (failInstall) throw new IllegalStateException("install");
                hooks.put(executable, (XposedInterface.Hooker) values[0]);
                return proxy(XposedInterface.HookHandle.class, (handle, event, ignored) -> {
                    if (event.getName().equals("unhook")) { hooks.remove(executable); return null; }
                    if (event.getName().equals("getExecutable")) return executable;
                    return null;
                });
            });
        });
    }
    static Object invoke(Executable method, AtomicInteger calls, RuntimeException hostFailure) throws Throwable {
        XposedInterface.Chain chain = (XposedInterface.Chain) proxy(XposedInterface.Chain.class, (self, operation, values) -> {
            return switch (operation.getName()) {
                case "getThisObject" -> null;
                case "getArgs" -> List.of(2);
                case "getExecutable" -> method;
                case "proceed", "proceedWith" -> {
                    calls.incrementAndGet();
                    if (hostFailure != null) throw hostFailure;
                    Object[] actual = values == null || values.length == 0 ? new Object[]{2} :
                            (Object[]) values[values.length - 1];
                    yield (int) actual[0] + 1;
                }
                default -> throw new UnsupportedOperationException();
            };
        });
        return hooks.get(method).intercept(chain);
    }
    public static void main(String[] args) throws Throwable {
        Executable method = RuntimeHookChecks.class.getMethod("target", int.class);
        try (RuntimeServices services = new RuntimeServices(api(), failure -> errors++)) {
            AtomicInteger calls = new AtomicInteger();
            AutoCloseable hook = services.modify(method, "mention", call -> { call.argument(0, 7); return call.proceed(); });
            check(invoke(method, calls, null).equals(8) && calls.get() == 1);
            boolean rejected = false;
            try { services.modify(method, "other", call -> call.proceed()); } catch (java.util.concurrent.RejectedExecutionException expected) { rejected = true; }
            check(rejected); hook.close(); hook.close(); check(hooks.isEmpty());
            hook = services.modify(method, "mention", call -> { call.proceed(); throw new IllegalStateException("post"); });
            calls.set(0); check(invoke(method, calls, null).equals(3) && calls.get() == 1); hook.close();
            hook = services.modify(method, "mention", call -> { call.argument(0, 7); throw new IllegalStateException("pre"); });
            calls.set(0); check(invoke(method, calls, null).equals(3) && calls.get() == 1); hook.close();
            hook = services.modify(method, "mention", call -> call.proceed());
            RuntimeException nativeFailure = new RuntimeException("host");
            calls.set(0);
            try { invoke(method, calls, nativeFailure); throw new AssertionError(); }
            catch (RuntimeException expected) { check(expected == nativeFailure && calls.get() == 1); }
            hook.close();
            failInstall = true;
            try { services.modify(method, "mention", call -> call.proceed()); throw new AssertionError(); }
            catch (IllegalStateException expected) { }
            failInstall = false;
            hook = services.modify(method, "mention", call -> 99); calls.set(0);
            check(invoke(method, calls, null).equals(99) && calls.get() == 0); hook.close();
            check(errors == 2 && hooks.isEmpty());
        }
        System.out.println("PASS: API102 mutation, exclusive target, unhook/reopen, pre/post failure fallback executes native once, native failure propagation, install rollback");
    }
}