package com.nice.mm.runtime;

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

/** Reviewed AddMsg chain: two exact targets per profile; independent payment, script and media observers. */
final class SharedPaymentMessages {
    @FunctionalInterface
    interface Installer {
        AutoCloseable install(Executable method, FeatureInterceptor interceptor) throws Exception;
    }

    private static final Callback[] EMPTY = new Callback[0];
    private static final class Callback {
        final String feature;
        final FeatureInterceptor action;
        volatile boolean active = true;

        Callback(String feature, FeatureInterceptor action) {
            this.feature = feature;
            this.action = action;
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

    SharedPaymentMessages(Installer installer, ResourceBudget handles, ResourceBudget paymentTargets,
                         Consumer<Throwable> errors) {
        this.installer = installer;
        this.handles = handles;
        this.paymentTargets = paymentTargets;
        this.errors = errors;
    }

    static boolean accepts(Executable method, String feature) {
        if (!(feature.equals("auto_redpacket") || feature.equals("auto_transfer") || feature.equals("script_plugins") || feature.equals("auto_cache") || feature.equals("custom_notification") || feature.equals("real_name_tail") || feature.equals("group_leave_monitor")) || !(method instanceof Method target)
                || !target.getDeclaringClass().getName().equals("com.tencent.mm.plugin.messenger.foundation.a2")) return false;
        if ((feature.equals("auto_cache") || feature.equals("custom_notification") || feature.equals("group_leave_monitor")) && !target.getName().equals("b")) return false;
        String[] parameters = Arrays.stream(target.getParameterTypes()).map(Class::getName).toArray(String[]::new);
        return (target.getName().equals("b") && java.lang.reflect.Modifier.isStatic(target.getModifiers())
                && target.getReturnType().getName().equals("com.tencent.mm.modelbase.q0")
                && (Arrays.equals(parameters, new String[]{"com.tencent.mm.modelbase.p0", "pc5.p35", "tn3.e5"})
                    || Arrays.equals(parameters, new String[]{"com.tencent.mm.modelbase.p0", "gd5.e55", "gp3.e5"})))
            || (target.getName().equals("c") && !java.lang.reflect.Modifier.isStatic(target.getModifiers())
                && target.getReturnType() == void.class
                && (Arrays.equals(parameters, new String[]{"pc5.k4", "java.lang.Object", "int", "pc5.p35", "tn3.e5"})
                    || Arrays.equals(parameters, new String[]{"gd5.k4", "java.lang.Object", "int", "gd5.e55", "gp3.e5"})));
    }

    AutoCloseable subscribe(Executable method, String feature, FeatureInterceptor action) throws Exception {
        Objects.requireNonNull(action);
        if (!accepts(method, feature)) throw new IllegalArgumentException("Unsupported payment message owner or target");
        Callback callback = new Callback(feature, action);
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
                    if (targets.size() >= 2) throw new RejectedExecutionException("Payment message target capacity");
                    target = new Target();
                    targets.put(method, target);
                    created = true;
                } else if (target.installing || target.closing) {
                    throw new RejectedExecutionException("Payment message target unavailable");
                }
                for (Callback previous : target.callbacks) {
                    if (previous.feature.equals(feature))
                        throw new RejectedExecutionException("Payment message owner already installed");
                }
                // Allocate before native installation. No fallible registration work follows a new hook.
                next = Arrays.copyOf(target.callbacks, target.callbacks.length + 1);
                next[next.length - 1] = callback;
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
                if (!proceeded || hostFailure != null) throw new IllegalStateException("Payment message result unavailable");
                return result;
            }
            public Object proceed() throws Throwable {
                if (proceeded) throw new IllegalStateException("Payment message already proceeded");
                proceeded = true;
                try { return result = invoke(callbacks, index + 1, nativeCall); }
                catch (Throwable failure) { hostFailure = failure; throw failure; }
            }
            public Object proceedWith(Object receiver, Object[] arguments) throws Throwable {
                if (proceeded) throw new IllegalStateException("Payment message already proceeded");
                if (receiver != receiver() || arguments.length != argumentCount())
                    throw new IllegalArgumentException("Payment receiver replacement unsupported");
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
