package com.nice.mm.core.feature;

import java.lang.reflect.Executable;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
/** One native modifying hook per target in a payment generation; synchronous ordered callbacks.
 * Physical hooks stay owned by FeatureContext. Component close detaches only its callbacks.
 */
public final class PaymentHookRegistry implements AutoCloseable {
    @FunctionalInterface public interface Installer {
        void install(Executable method, FeatureInterceptor interceptor) throws Exception;
    }
    private record Callback(int phase, Consumer<FeatureInvocation> action) { }
    private static final Callback[] EMPTY = new Callback[0];
    private static final class Target { volatile Callback[] callbacks = EMPTY; boolean installing; }
    private final Map<Executable, Target> targets = new HashMap<>();
    private final Installer installer;
    private final BooleanSupplier active;
    private final Consumer<Throwable> errors;
    private final int targetLimit;
    private final int callbackLimit;
    private int count;
    private volatile boolean closed;
    private boolean failed;
    private Runnable rollback = () -> {};
    public PaymentHookRegistry(FeatureContext context) throws Exception {
        this(context::modify, context::isActive, context::report, 32, 128);
        rollback = context::abortInstallation;
        context.own(this);
    }
    public PaymentHookRegistry(Installer installer, BooleanSupplier active, Consumer<Throwable> errors,
                               int targetLimit, int callbackLimit) {
        if (targetLimit < 1 || callbackLimit < 1) throw new IllegalArgumentException("Invalid hook budget");
        this.installer = Objects.requireNonNull(installer);
        this.active = Objects.requireNonNull(active);
        this.errors = Objects.requireNonNull(errors);
        this.targetLimit = targetLimit;
        this.callbackLimit = callbackLimit;
    }
    public AutoCloseable subscribe(Executable method, boolean after,
                                   Consumer<FeatureInvocation> action) throws Exception {
        return subscribePhase(method, after ? 1 : 0, action);
    }
    /** Failure-only synchronous observation; original host exception is preserved. */
    public AutoCloseable subscribeFailure(Executable method, Consumer<FeatureInvocation> action) throws Exception {
        return subscribePhase(method, 2, action);
    }
    private AutoCloseable subscribePhase(Executable method, int phase, Consumer<FeatureInvocation> action) throws Exception {
        Objects.requireNonNull(method);
        Objects.requireNonNull(action);
        Target target;
        boolean install;
        try {
            synchronized (this) {
                if (closed || !active.getAsBoolean()) throw new RejectedExecutionException("Payment hooks closed");
                if (count >= callbackLimit) throw failInstallation();
                target = targets.get(method);
                install = target == null;
                if (install) {
                    if (targets.size() >= targetLimit) throw failInstallation();
                    target = new Target();
                    target.installing = true;
                    targets.put(method, target);
                } else if (target.installing) throw failInstallation();
            }
            Target installed = target;
            // Native installation can call back or transfer ownership into Session.
            // Do not hold the registry monitor across that external operation.
            if (install) installer.install(method, call -> {
                dispatch(installed, 0, call);
                Object result;
                try { result = call.proceed(); }
                catch (Throwable failure) { dispatch(installed, 2, call); throw failure; }
                dispatch(installed, 1, call);
                return result;
            });
            Callback callback = new Callback(phase, action);
            synchronized (this) {
                if (closed || !active.getAsBoolean()) throw failInstallation();
                if (count >= callbackLimit) throw failInstallation();
                target.installing = false;
                Callback[] previous = target.callbacks;
                Callback[] next = java.util.Arrays.copyOf(previous, previous.length + 1);
                next[previous.length] = callback;
                target.callbacks = next;
                count++;
            }
            return () -> remove(installed, callback);
        } catch (Exception | Error failure) {
            synchronized (this) { failInstallation(); }
            rollback.run();
            throw failure;
        }
    }
    /** A component may catch reflective failures; the aggregate installer must still fail closed. */
    public synchronized void requireHealthy() {
        if(failed || closed || !active.getAsBoolean())
            throw new RejectedExecutionException("Payment hook installation unavailable");
    }
    public void invalidateInstallation() {
        synchronized (this) { failInstallation(); }
        rollback.run();
    }
    private RejectedExecutionException failInstallation() {
        failed=true;
        close();
        return new RejectedExecutionException("Payment hook installation unavailable");
    }
    private void dispatch(Target target, int phase, FeatureInvocation call) {
        for (Callback callback : target.callbacks) {
            if (closed || !active.getAsBoolean()) return;
            if (callback.phase() != phase) continue;
            try { callback.action().accept(call); }
            catch (Throwable failure) {
                try { errors.accept(failure); } catch (Throwable ignored) { /* Isolate reporting. */ }
            }
        }
    }
    private synchronized void remove(Target target, Callback callback) {
        Callback[] previous = target.callbacks;
        for (int i = 0; i < previous.length; i++) {
            if (previous[i] != callback) continue;
            Callback[] next = new Callback[previous.length - 1];
            System.arraycopy(previous, 0, next, 0, i);
            System.arraycopy(previous, i + 1, next, i, previous.length - i - 1);
            target.callbacks = next;
            count--;
            return;
        }
    }
    public synchronized int targetCount() { return targets.size(); }
    public synchronized int callbackCount() { return count; }
    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        for (Target target : targets.values()) target.callbacks = EMPTY;
        targets.clear();
        count = 0;
    }
}
