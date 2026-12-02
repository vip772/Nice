package com.nice.mm.runtime;

import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Executable;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** API102 boundary only: all hook registration, ordering and lifecycle belong to RuntimeServices. */
public final class Api102Driver {
    private final Map<Executable, XposedInterface.Hooker> installed = new LinkedHashMap<>();
    public int installAttempts;
    public int unhookAttempts;
    public int failInstallAt = -1;
    public int failUnhookAt = -1;
    public Executable failInstallTarget;
    public Executable failUnhookTarget;
    public final RuntimeException installationFailure = new IllegalStateException("fixture native hook installation");
    public final RuntimeException unhookFailure = new IllegalStateException("fixture native hook removal");

    public XposedInterface api() {
        return proxy(XposedInterface.class, (self, method, args) -> {
            if (method.getDeclaringClass() == Object.class) return objectMethod(self, method, args);
            if (!method.getName().equals("hook")) throw new UnsupportedOperationException("Unexpected API102 call: " + method);
            Executable target = (Executable) args[0];
            return proxy(XposedInterface.HookBuilder.class, (builder, operation, values) -> {
                if (operation.getDeclaringClass() == Object.class) return objectMethod(builder, operation, values);
                if (operation.getName().equals("setExceptionMode")) return builder;
                if (!operation.getName().equals("intercept")) throw new UnsupportedOperationException("Unexpected hook builder call: " + operation);
                synchronized (this) {
                    if (++installAttempts == failInstallAt || target.equals(failInstallTarget)) throw installationFailure;
                    if (installed.containsKey(target)) throw new AssertionError("Duplicate physical Hook: " + target);
                    XposedInterface.Hooker callback = (XposedInterface.Hooker) values[0];
                    installed.put(target, callback);
                    return proxy(XposedInterface.HookHandle.class, (handle, event, ignored) -> {
                        if (event.getDeclaringClass() == Object.class) return objectMethod(handle, event, ignored);
                        if (event.getName().equals("getExecutable")) return target;
                        if (!event.getName().equals("unhook")) throw new UnsupportedOperationException("Unexpected hook handle call: " + event);
                        synchronized (Api102Driver.this) {
                            if (++unhookAttempts == failUnhookAt || target.equals(failUnhookTarget)) throw unhookFailure;
                            if (installed.get(target) == callback) installed.remove(target);
                        }
                        return null;
                    });
                }
            });
        });
    }
    public synchronized Set<Executable> targets() { return Set.copyOf(installed.keySet()); }
    public synchronized XposedInterface.Hooker capture(Executable target) {
        XposedInterface.Hooker hook = installed.get(target);
        if (hook == null) throw new AssertionError("No installed native Hook: " + target);
        return hook;
    }
    public void clearFailures() {
        failInstallAt = -1; failUnhookAt = -1;
        failInstallTarget = null; failUnhookTarget = null;
    }
    @FunctionalInterface public interface NativeCall {
        Object invoke(Object receiver, Object[] arguments) throws Throwable;
    }
    public Call call(Executable target, Object receiver, Object[] arguments, NativeCall nativeCall) {
        return new Call(target, receiver, arguments, nativeCall);
    }
    public final class Call {
        private final Executable target;
        private final Object receiver;
        private final Object[] arguments;
        private final NativeCall nativeCall;
        public int nativeCalls;
        public Object nativeResult;
        public Throwable nativeFailure;
        public Object lastNativeReceiver;
        public Object[] lastNativeArguments;
        private Call(Executable target, Object receiver, Object[] arguments, NativeCall nativeCall) {
            this.target = target; this.receiver = receiver;
            this.arguments = arguments.clone(); this.nativeCall = nativeCall;
        }
        public Object invoke() throws Throwable {
            XposedInterface.Hooker hook;
            synchronized (Api102Driver.this) { hook = installed.get(target); }
            return hook == null ? proceed(receiver, arguments) : invokeCaptured(hook);
        }
        /** A captured physical callback can deliberately be delivered after registry close/reopen. */
        public Object invokeCaptured(XposedInterface.Hooker hook) throws Throwable {
            XposedInterface.Chain chain = proxy(XposedInterface.Chain.class, (self, operation, values) -> {
                if (operation.getDeclaringClass() == Object.class) return objectMethod(self, operation, values);
                return switch (operation.getName()) {
                    case "getThisObject" -> receiver;
                    case "getArgs" -> Arrays.asList(arguments.clone());
                    case "getExecutable" -> target;
                    case "proceed" -> proceed(receiver, values == null || values.length == 0 ? arguments : (Object[]) values[0]);
                    case "proceedWith" -> {
                        if (Modifier.isStatic(target.getModifiers())) throw new IllegalArgumentException("API102 static call cannot replace receiver");
                        yield proceed(values[0], (Object[]) values[1]);
                    }
                    default -> throw new UnsupportedOperationException("Unexpected API102 chain call: " + operation);
                };
            });
            return hook.intercept(chain);
        }
        private Object proceed(Object currentReceiver, Object[] currentArguments) throws Throwable {
            nativeCalls++;
            lastNativeReceiver = currentReceiver;
            lastNativeArguments = currentArguments.clone();
            try { return nativeResult = nativeCall.invoke(currentReceiver, currentArguments); }
            catch (Throwable failure) { nativeFailure = failure; throw failure; }
        }
    }
    private static Object objectMethod(Object self, Method method, Object[] args) {
        return switch (method.getName()) {
            case "equals" -> self == args[0];
            case "hashCode" -> System.identityHashCode(self);
            case "toString" -> "API102 fixture " + self.getClass().getInterfaces()[0].getSimpleName();
            default -> throw new UnsupportedOperationException(method.toString());
        };
    }
    private static <T> T proxy(Class<T> type, InvocationHandler callback) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, callback));
    }
}
