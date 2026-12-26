package com.nice.mm.runtime;

import android.content.ContentValues;
import com.nice.mm.core.feature.FeatureInterceptor;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/** Exact writes: chat recall, SNS table transform, payment, then ordered read-only group observations. */
final class SharedDatabaseWrites {
    @FunctionalInterface
    interface Installer {
        AutoCloseable install(Executable method, FeatureInterceptor interceptor) throws Exception;
    }

    private static final Callback[] EMPTY = new Callback[0];
    private static final class Callback {
        final String feature;
        final FeatureInterceptor action;
        final Consumer<FeatureInvocation> observer;
        volatile boolean active = true;

        Callback(String feature, FeatureInterceptor action) {
            this.feature = feature;
            this.action = action;
            this.observer = null;
        }

        Callback(String feature, Consumer<FeatureInvocation> observer) {
            this.feature = feature;
            this.action = null;
            this.observer = observer;
        }
    }

    private static final class Target {
        volatile Callback[] callbacks = EMPTY;
        AutoCloseable hook;
        boolean installing = true;
        boolean closing;
    }

    private final Map<Executable, Target> targets = new HashMap<>();
    private final Installer installer;
    private final ResourceBudget handles;
    private final ResourceBudget paymentTargets;
    private final Consumer<Throwable> errors;

    SharedDatabaseWrites(Installer installer, ResourceBudget handles, ResourceBudget paymentTargets,
                         Consumer<Throwable> errors) {
        this.installer = installer;
        this.handles = handles;
        this.paymentTargets = paymentTargets;
        this.errors = errors;
    }

    /** Existing modifying owners; the managed script journal has its own entry below. */
    static boolean accepts(Executable method, String feature) {
        int operation = operation(method);
        return operation != 0 && (feature.equals("auto_redpacket") || feature.equals("group_leave_monitor")
                || operation == 2 && feature.equals("anti_recall")
                || operation == 2 && feature.equals("sns_anti_recall"));
    }

    static boolean acceptsScriptRoster(Executable method, String feature) {
        return scriptRosterWrite(operation(method), feature);
    }

    private static boolean scriptRosterWrite(int operation, String feature) {
        return (operation == 1 || operation == 2) && com.nice.mm.core.feature.ScriptPluginSettings.ID.equals(feature);
    }

    static boolean acceptsAfter(Executable method, String feature) {
        if ("group_rename_monitor".equals(feature)) return operation(method) == 1 || operation(method) == 2;
        return ("pinned_groups".equals(feature) || "member_title".equals(feature) || "input_hint".equals(feature)) && operation(method) != 0;
    }

    private static int operation(Executable executable) {
        if (!(executable instanceof Method method)
                || java.lang.reflect.Modifier.isStatic(method.getModifiers())) return 0;
        String owner = method.getDeclaringClass().getName();
        if (!(owner.equals("com.tencent.wcdb.database.SQLiteDatabase")
                || owner.equals("com.tencent.wcdb.compat.SQLiteDatabase")
                || owner.equals("android.database.sqlite.SQLiteDatabase"))) return 0;
        Class<?>[] args = method.getParameterTypes();
        if (method.getName().equals("insertWithOnConflict") && method.getReturnType() == long.class
                && Arrays.equals(args, new Class<?>[]{String.class, String.class, ContentValues.class, int.class})) return 1;
        if (method.getName().equals("updateWithOnConflict") && method.getReturnType() == int.class
                && Arrays.equals(args, new Class<?>[]{String.class, ContentValues.class, String.class, String[].class, int.class})) return 2;
        if (method.getName().equals("delete") && method.getReturnType() == int.class
                && Arrays.equals(args, new Class<?>[]{String.class, String.class, String[].class})) return 3;
        return 0;
    }

    AutoCloseable after(Executable method, String feature, Consumer<FeatureInvocation> observer) throws Exception {
        Objects.requireNonNull(observer);
        if (!acceptsAfter(method, feature)) throw new IllegalArgumentException("Unsupported database observer");
        return register(method, new Callback(feature, observer));
    }

    private static FeatureInvocation readOnlyInvocation(FeatureInvocation call, Object result) {
        return new FeatureInvocation() {
            public Object receiver() { return call.receiver(); }
            public Object argument(int index) { return call.argument(index); }
            public int argumentCount() { return call.argumentCount(); }
            public Object result() { return result; }
            public void argument(int index, Object value) { throw readOnly(); }
            public Object proceed() { throw readOnly(); }
            public Object proceedWith(Object receiver, Object[] args) { throw readOnly(); }
            private UnsupportedOperationException readOnly() {
                return new UnsupportedOperationException("Database observation is read-only");
            }
        };
    }

    AutoCloseable subscribe(Executable method, String feature, FeatureInterceptor action) throws Exception {
        Objects.requireNonNull(action);
        if (!accepts(method, feature)) throw new IllegalArgumentException("Unsupported database write owner or target");
        return register(method, new Callback(feature, action));
    }

    AutoCloseable subscribeScriptRoster(Executable method, String feature, FeatureInterceptor action) throws Exception {
        if (!acceptsScriptRoster(method, feature)) throw new IllegalArgumentException("Unsupported roster write target");
        return register(method, new Callback(feature, Objects.requireNonNull(action)));
    }

    private static int order(String feature) {
        return switch (feature) {
            case "anti_recall" -> 0;
            case "sns_anti_recall" -> 1;
            case "auto_redpacket" -> 2;
            // After observers unwind in reverse order, so pinned groups observe the result first.
            case "member_title" -> 3;
            case "pinned_groups" -> 4;
            // Observers unwind in reverse order; existing observers retain their relative order.
            case "input_hint" -> 5;
            case "group_leave_monitor" -> 6;
            case "group_rename_monitor" -> 7;
            case "script_plugins" -> 8;
            default -> throw new IllegalArgumentException("Unsupported database owner");
        };
    }

    private AutoCloseable register(Executable method, Callback callback) throws Exception {
        String feature = callback.feature;
        AutoCloseable permit = handles.reserve(feature, 1);
        AutoCloseable paymentPermit;
        try {
            paymentPermit = feature.equals("auto_redpacket") ? paymentTargets.reserve(feature, 1) : null;
        } catch (Exception | Error failure) {
            permit.close();
            throw failure;
        }
        Target target = null;
        boolean created = false;
        try {
            Callback[] next;
            Subscription subscription;
            synchronized (targets) {
                target = targets.get(method);
                if (target == null) {
                    if (targets.size() >= 9) throw new RejectedExecutionException("Database write target capacity");
                    target = new Target();
                    targets.put(method, target);
                    created = true;
                } else if (target.installing || target.closing) {
                    throw new RejectedExecutionException("Database write target unavailable");
                }
                for (Callback previous : target.callbacks) {
                    if (previous.feature.equals(feature))
                        throw new RejectedExecutionException("Database write owner already installed");
                }
                // Allocate before native installation. No fallible registration work follows a new hook.
                next = Arrays.copyOf(target.callbacks, target.callbacks.length + 1);
                next[next.length - 1] = callback;
                Arrays.sort(next, java.util.Comparator.comparingInt(value -> order(value.feature)));
                subscription = new Subscription(method, target, callback, permit, paymentPermit);
                if (!created) target.callbacks = next;
            }
            if (created) {
                Target installed = target;
                target.hook = installer.install(method, call -> invoke(installed.callbacks, 0, call));
                synchronized (targets) {
                    target.callbacks = next;
                    target.installing = false;
                }
            }
            return subscription;
        } catch (Exception | Error failure) {
            if (created) {
                synchronized (targets) { targets.remove(method, target); }
            }
            permit.close();
            if (paymentPermit != null) paymentPermit.close();
            throw failure;
        }
    }

    private final class Subscription implements AutoCloseable {
        private final Executable method;
        private final Target target;
        private final Callback callback;
        private final AutoCloseable permit;
        private final AutoCloseable paymentPermit;
        private boolean closed;

        Subscription(Executable method, Target target, Callback callback,
                     AutoCloseable permit, AutoCloseable paymentPermit) {
            this.method = method;
            this.target = target;
            this.callback = callback;
            this.permit = permit;
            this.paymentPermit = paymentPermit;
        }

        @Override public synchronized void close() throws Exception {
            if (closed) return;
            boolean last;
            synchronized (targets) {
                callback.active = false;
                Callback[] previous = target.callbacks;
                int index = -1;
                for (int i = 0; i < previous.length; i++) if (previous[i] == callback) { index = i; break; }
                if (index >= 0) {
                    Callback[] remaining = previous.length == 1 ? EMPTY : new Callback[previous.length - 1];
                    System.arraycopy(previous, 0, remaining, 0, index);
                    System.arraycopy(previous, index + 1, remaining, index, previous.length - index - 1);
                    target.callbacks = remaining;
                }
                last = target.callbacks.length == 0;
                if (last) target.closing = true;
            }
            // Native cleanup never holds the map lock. Failure retains the target and both permits
            // for this same subscription's close retry; new owners cannot bypass a failed unhook.
            if (last) {
                target.hook.close();
                synchronized (targets) { targets.remove(method, target); }
            }
            permit.close();
            if (paymentPermit != null) paymentPermit.close();
            closed = true;
        }
    }

    private Object invoke(Callback[] callbacks, int index, FeatureInvocation nativeCall) throws Throwable {
        if (index == callbacks.length) return nativeCall.proceed();
        Callback callback = callbacks[index];
        if (!callback.active) return invoke(callbacks, index + 1, nativeCall);
        if (callback.observer != null) {
            // Observe on the way out, only after a successful downstream call.
            Object result = invoke(callbacks, index + 1, nativeCall);
            if (callback.active) {
                try { callback.observer.accept(readOnlyInvocation(nativeCall, result)); }
                catch (Throwable failure) {
                    try { errors.accept(failure); } catch (Throwable ignored) { /* Isolate reporting. */ }
                }
            }
            return result;
        }
        final class Invocation implements FeatureInvocation {
            private boolean proceeded;
            private Object result;
            private Throwable hostFailure;
            private Object[] originalArguments;

            public Object receiver() { return nativeCall.receiver(); }
            public Object argument(int offset) { return nativeCall.argument(offset); }
            public int argumentCount() { return nativeCall.argumentCount(); }
            public void argument(int offset, Object value) {
                if (originalArguments == null) {
                    originalArguments = new Object[argumentCount()];
                    for (int i = 0; i < originalArguments.length; i++) originalArguments[i] = argument(i);
                }
                nativeCall.argument(offset, value);
            }
            public Object result() {
                if (!proceeded || hostFailure != null) throw new IllegalStateException("Database write result unavailable");
                return result;
            }
            public Object proceed() throws Throwable {
                if (proceeded) throw new IllegalStateException("Database write already proceeded");
                proceeded = true;
                try { return result = invoke(callbacks, index + 1, nativeCall); }
                catch (Throwable failure) { hostFailure = failure; throw failure; }
            }
            public Object proceedWith(Object receiver, Object[] arguments) throws Throwable {
                if (proceeded) throw new IllegalStateException("Database write already proceeded");
                if (receiver != receiver() || arguments.length != argumentCount())
                    throw new IllegalArgumentException("Database receiver replacement unsupported");
                for (int i = 0; i < arguments.length; i++) argument(i, arguments[i]);
                return proceed();
            }
            void restoreArguments() {
                if (originalArguments != null) {
                    for (int i = 0; i < originalArguments.length; i++) nativeCall.argument(i, originalArguments[i]);
                }
            }
        }
        Invocation invocation = new Invocation();
        try {
            Object result = callback.action.invoke(invocation);
            if (invocation.hostFailure != null) throw invocation.hostFailure;
            return result;
        }
        catch (Throwable failure) {
            if (invocation.hostFailure != null) throw invocation.hostFailure;
            try { errors.accept(failure); } catch (Throwable ignored) { /* Isolate reporting. */ }
            if (invocation.proceeded) return invocation.result;
            invocation.restoreArguments();
            return invocation.proceed();
        }
    }
}
