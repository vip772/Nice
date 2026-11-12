package com.nice.mm.runtime.plugin;

import com.nice.mm.core.feature.FeatureInvocation;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** API 2 trusted host facade. Blocking capabilities are worker-only. */
public final class PluginApi {
    final PluginOwner owner;
    private final Map<String, AutoCloseable> hooks = new ConcurrentHashMap<>();
    PluginApi(PluginOwner owner) { this.owner = owner; }
    public Class<?> findClass(String name) throws Exception {
        owner.requireWorker();
        return Class.forName(name, false, owner.application.getClassLoader());
    }
    public Method method(Class<?> type, String name, Class<?>[] parameters) throws Exception {
        owner.requireWorker();
        Method method = type.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }
    public Object field(Object target, String name) throws Exception {
        owner.check();
        Class<?> type = target instanceof Class<?> cls ? cls : target.getClass();
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target instanceof Class<?> ? null : target);
            } catch (NoSuchFieldException missing) { /* Search inherited state. */ }
        }
        throw new NoSuchFieldException("Host field missing");
    }
    public Object invoke(Method method, Object target, Object[] arguments) throws Throwable {
        owner.check();
        try { return method.invoke(target, arguments); }
        catch (InvocationTargetException failure) { throw failure.getCause(); }
    }
    public synchronized String hook(Method method, String phase, String callback) throws Exception {
        owner.requireWorker();
        if (!Set.of("before", "after", "replace").contains(phase) || hooks.size() >= 8)
            throw new IllegalArgumentException("Hook phase or capacity");
        String token = UUID.randomUUID().toString();
        AutoCloseable handle = owner.feature.exclusiveModification(method, call -> {
            if (!owner.active()) return call.proceed();
            Call frame = new Call(call);
            try {
                if (phase.equals("before")) owner.synchronous(callback, frame);
                if (!phase.equals("replace") && !frame.completed) frame.proceed();
                if (phase.equals("after") || phase.equals("replace")) owner.synchronous(callback, frame);
                if (!frame.completed) throw new IllegalStateException("Replacement did not complete");
                return frame.finish();
            } catch (PluginOwner.ScriptFailure failure) {
                owner.feature.report(failure);
                return frame.completed ? frame.finish() : call.proceed();
            } finally { frame.expire(); }
        });
        try { owner.own(handle); }
        catch (Exception failure) { handle.close(); throw failure; }
        hooks.put(token, handle);
        return token;
    }
    public void unhook(String token) throws Exception {
        owner.requireWorker();
        AutoCloseable handle = hooks.get(token);
        if (handle == null) throw new IllegalArgumentException("Unknown hook");
        owner.release(handle);
        hooks.remove(token, handle);
    }
    public Map<String, Object> status() { return owner.runtimeStatus(); }
    public String later(String callback, Object value, long millis) { return owner.later(callback, value, millis); }
    public boolean cancel(String token) { return owner.cancelDelay(token); }
    public void background(String callback, Object value) { owner.event(callback, value); }
    void clear() { hooks.clear(); }

    /** Thread-bound invocation, invalid immediately after the interceptor returns. */
    public static final class Call {
        private FeatureInvocation nativeCall;
        private final Thread thread = Thread.currentThread();
        private boolean completed;
        private Object result;
        private Throwable error;
        Call(FeatureInvocation call) { nativeCall = call; }
        private void valid() {
            if (nativeCall == null || thread != Thread.currentThread())
                throw new IllegalStateException("Hook invocation expired");
        }
        public Object receiver() { valid(); return nativeCall.receiver(); }
        public int size() { valid(); return nativeCall.argumentCount(); }
        public Object argument(int index) { valid(); return nativeCall.argument(index); }
        public void argument(int index, Object value) { valid(); if (completed) throw new IllegalStateException("Host completed"); nativeCall.argument(index, value); }
        public Object proceed() {
            valid();
            if (completed) throw new IllegalStateException("Host already completed");
            completed = true;
            try { result = nativeCall.proceed(); }
            catch (Throwable failure) { error = failure; }
            return result;
        }
        public Object result() { valid(); return result; }
        public Throwable error() { valid(); return error; }
        public void result(Object value) { valid(); completed = true; result = value; error = null; }
        public void error(Throwable value) { valid(); completed = true; error = Objects.requireNonNull(value); result = null; }
        Object finish() throws Throwable { if (error != null) throw error; return result; }
        void expire() { nativeCall = null; result = null; error = null; }
    }
}