package com.nice.mm.runtime;

import android.content.ContentValues;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.util.ArrayList;
import java.util.concurrent.RejectedExecutionException;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;

/** Real RuntimeServices/API102 adapter; explicit SQLite host fixture, no Android execution. */
public final class PaymentDatabaseCoexistenceChecks {
    public static void run() throws Throwable {
        for (Class<?> owner : java.util.List.of(com.tencent.wcdb.database.SQLiteDatabase.class,
                com.tencent.wcdb.compat.SQLiteDatabase.class, android.database.sqlite.SQLiteDatabase.class)) {
        Method write = owner.getDeclaredMethod("updateWithOnConflict",
                String.class, ContentValues.class, String.class, String[].class, int.class);
        for (boolean recallFirst : new boolean[]{true, false}) {
            for (boolean closeRecallFirst : new boolean[]{true, false}) {
                try (var services = new RuntimeServices(RuntimeHookChecks.api(), failure -> { throw new AssertionError(failure); })) {
                    var observed = new AtomicInteger();
                    var blocked = new java.util.concurrent.atomic.AtomicBoolean();
                    com.nice.mm.core.feature.FeatureInterceptor recall = call -> blocked.get() ? 1 : call.proceed();
                    com.nice.mm.core.feature.FeatureInterceptor payment = call -> { Object result = call.proceed(); observed.incrementAndGet(); return result; };
                    AutoCloseable first = services.modify(write, recallFirst ? "anti_recall" : "auto_redpacket", recallFirst ? recall : payment);
                    AutoCloseable second = services.modify(write, recallFirst ? "auto_redpacket" : "anti_recall", recallFirst ? payment : recall);
                    check(RuntimeHookChecks.hooks.size() == 1);
                    var nativeCalls = new AtomicInteger();
                    invoke(write, nativeCalls);
                    check(nativeCalls.get() == 1 && observed.get() == 1);
                    blocked.set(true); invoke(write, nativeCalls);
                    check(nativeCalls.get() == 1 && observed.get() == 1);
                    (recallFirst == closeRecallFirst ? first : second).close();
                    blocked.set(false); invoke(write, nativeCalls);
                    check(nativeCalls.get() == 2 && observed.get() == (closeRecallFirst ? 2 : 1));
                    (recallFirst == closeRecallFirst ? second : first).close();
                    check(RuntimeHookChecks.hooks.isEmpty());
                }
            }
        }
        failures(write);
        registrationAndCleanup(write);
        budgetRollback(write);
        }
        System.out.println("PASS real RuntimeServices payment/anti-recall shared database write: both install/close orders, guard before observation, native once, argument rollback, host/module failures, late callbacks, failed-unhook retry, budgets, 20 reopen cycles, all three backends");
    }
    private static void failures(Method write) throws Throwable {
        for (boolean after : new boolean[]{false, true}) {
            var errors = new ArrayList<Throwable>();
            try (var services = new RuntimeServices(RuntimeHookChecks.api(), errors::add)) {
                var observed = new AtomicInteger();
                try (var payment = services.modify(write, "auto_redpacket", call -> {
                    check(call.argument(0).equals("message"));
                    Object result = call.proceed();
                    observed.incrementAndGet();
                    return result;
                }); var recall = services.modify(write, "anti_recall", call -> {
                    if (after) call.proceed();
                    else call.argument(0, "mutated_before_failure");
                    throw new IllegalStateException("module fixture failure");
                })) {
                    var calls = new AtomicInteger();
                    check(invoke(write, calls, null).equals(1));
                    check(calls.get() == 1 && observed.get() == 1 && errors.size() == 1);
                }
            }
        }
        var errors = new ArrayList<Throwable>();
        try (var services = new RuntimeServices(RuntimeHookChecks.api(), errors::add)) {
            var observed = new AtomicInteger();
            try (var recall = services.modify(write, "anti_recall", call -> call.proceed());
                 var payment = services.modify(write, "auto_redpacket", call -> {
                     Object result = call.proceed(); observed.incrementAndGet(); return result;
                 })) {
                var calls = new AtomicInteger();
                var failure = new IllegalStateException("host fixture failure");
                try { invoke(write, calls, failure); throw new AssertionError("Host exception was lost"); }
                catch (IllegalStateException actual) { check(actual == failure); }
                check(calls.get() == 1 && observed.get() == 0 && errors.isEmpty());
            }
            try (var recall = services.modify(write, "anti_recall", call -> {
                Object result = call.proceed();
                call.proceedWith(call.receiver(), new Object[call.argumentCount()]);
                return result;
            }); var payment = services.modify(write, "auto_redpacket", call -> call.proceed())) {
                var calls = new AtomicInteger();
                check(invoke(write, calls, null).equals(1) && calls.get() == 1);
            }
        }
    }
    private static void registrationAndCleanup(Method write) throws Throwable {
        try (var services = new RuntimeServices(RuntimeHookChecks.api(), failure -> { throw new AssertionError(failure); })) {
            RuntimeHookChecks.failInstall = true;
            try {
                services.modify(write, "auto_redpacket", call -> call.proceed());
                throw new AssertionError("Expected installation refusal");
            } catch (IllegalStateException expected) { check(RuntimeHookChecks.hooks.isEmpty()); }
            finally { RuntimeHookChecks.failInstall = false; }
            var observed = new AtomicInteger();
            AutoCloseable payment = services.modify(write, "auto_redpacket", call -> {
                observed.incrementAndGet(); return call.proceed();
            });
            rejected(() -> services.modify(write, "auto_redpacket", call -> call.proceed()));
            rejected(() -> services.modify(write, "unreviewed_owner", call -> call.proceed()));
            AutoCloseable recall = services.modify(write, "anti_recall", call -> call.proceed());
            payment.close();
            RuntimeHookChecks.failUnhook = true;
            try { recall.close(); throw new AssertionError("Expected cleanup refusal"); }
            catch (IllegalStateException expected) { check(RuntimeHookChecks.hooks.size() == 1); }
            finally { RuntimeHookChecks.failUnhook = false; }
            rejected(() -> services.modify(write, "auto_redpacket", call -> call.proceed()));
            var calls = new AtomicInteger(); invoke(write, calls);
            check(calls.get() == 1 && observed.get() == 0);
            recall.close(); recall.close(); payment.close();
            check(RuntimeHookChecks.hooks.isEmpty());
            for (int cycle = 0; cycle < 20; cycle++) {
                try (var reopened = services.modify(write, "auto_redpacket", call -> call.proceed())) {
                    check(RuntimeHookChecks.hooks.size() == 1);
                }
                check(RuntimeHookChecks.hooks.isEmpty());
            }
        }
    }
    private static void budgetRollback(Method write) throws Exception {
        var handles = new ResourceBudget(4, 2, 2);
        var payments = new ResourceBudget(1, 1, 1);
        var installs = new AtomicInteger(); var physical = new AtomicInteger();
        var failClose = new java.util.concurrent.atomic.AtomicBoolean();
        var sharing = new SharedDatabaseWrites((method, callback) -> {
            if (installs.getAndIncrement() == 0) throw new IllegalStateException("install fixture failure");
            physical.incrementAndGet();
            return () -> {
                if (failClose.get()) throw new IllegalStateException("unhook fixture failure");
                physical.decrementAndGet();
            };
        }, handles, payments, failure -> { throw new AssertionError(failure); });
        try { sharing.subscribe(write, "auto_redpacket", call -> call.proceed()); throw new AssertionError(); }
        catch (IllegalStateException expected) { check(handles.used() == 0 && payments.used() == 0 && physical.get() == 0); }
        AutoCloseable payment = sharing.subscribe(write, "auto_redpacket", call -> call.proceed());
        AutoCloseable recall = sharing.subscribe(write, "anti_recall", call -> call.proceed());
        rejected(() -> sharing.subscribe(write, "auto_redpacket", call -> call.proceed()));
        check(handles.used() == 2 && payments.used() == 1 && physical.get() == 1);
        recall.close(); check(handles.used() == 1 && payments.used() == 1);
        failClose.set(true);
        try { payment.close(); throw new AssertionError(); }
        catch (IllegalStateException expected) { check(handles.used() == 1 && payments.used() == 1 && physical.get() == 1); }
        rejected(() -> sharing.subscribe(write, "anti_recall", call -> call.proceed()));
        check(handles.used() == 1 && payments.used() == 1);
        failClose.set(false); payment.close();
        check(handles.used() == 0 && payments.used() == 0 && physical.get() == 0);
    }
    @FunctionalInterface private interface Registration { AutoCloseable open() throws Exception; }
    private static void rejected(Registration registration) throws Exception {
        try (var ignored = registration.open()) { throw new AssertionError("Expected target refusal"); }
        catch (RejectedExecutionException expected) { }
    }
    private static void invoke(Method method, AtomicInteger calls) throws Throwable { invoke(method, calls, null); }
    private static Object invoke(Method method, AtomicInteger calls, RuntimeException failure) throws Throwable {
        return RuntimeHookChecks.invokeArguments(method, calls, failure,
                java.util.Arrays.asList("message", null, "msgId=?", new String[]{"1"}, 0));
    }
    private static void check(boolean condition) { if (!condition) throw new AssertionError(); }
}
