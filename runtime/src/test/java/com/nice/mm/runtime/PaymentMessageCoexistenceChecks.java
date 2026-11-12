package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureInterceptor;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** Real API102 RuntimeServices and production sharing adapter; exact 3180 host signature fixtures. */
public final class PaymentMessageCoexistenceChecks {
    public static void run() throws Throwable {
        Class<?> owner = com.tencent.mm.plugin.messenger.foundation.a2.class;
        Method wrapped = owner.getDeclaredMethod("b", com.tencent.mm.modelbase.p0.class, pc5.p35.class, tn3.e5.class);
        Method direct = owner.getDeclaredMethod("c", pc5.k4.class, Object.class, int.class, pc5.p35.class, tn3.e5.class);
        for (Method method : List.of(wrapped, direct)) {
            for (boolean transferFirst : new boolean[]{false, true}) {
                for (boolean closeTransferFirst : new boolean[]{false, true}) {
                    var errors = new ArrayList<Throwable>();
                    try (var resources = new RuntimeServices(RuntimeHookChecks.api(), errors::add)) {
                        var transfer = new AtomicInteger();
                        var redpacket = new AtomicInteger();
                        FeatureInterceptor a = call -> { transfer.incrementAndGet(); return call.proceed(); };
                        FeatureInterceptor b = call -> { redpacket.incrementAndGet(); return call.proceed(); };
                        AutoCloseable first = resources.modify(method, transferFirst ? "auto_transfer" : "auto_redpacket", transferFirst ? a : b);
                        AutoCloseable second = resources.modify(method, transferFirst ? "auto_redpacket" : "auto_transfer", transferFirst ? b : a);
                        check(RuntimeHookChecks.hooks.size() == 1);
                        var host = new AtomicInteger();
                        invoke(method, host, null);
                        check(host.get() == 1 && transfer.get() == 1 && redpacket.get() == 1);
                        (transferFirst == closeTransferFirst ? first : second).close();
                        invoke(method, host, null);
                        check(host.get() == 2 && transfer.get() == (closeTransferFirst ? 1 : 2)
                                && redpacket.get() == (closeTransferFirst ? 2 : 1));
                        (transferFirst == closeTransferFirst ? second : first).close();
                        check(RuntimeHookChecks.hooks.isEmpty() && errors.isEmpty());
                    }
                }
            }
            plugins(method);
            failures(method);
            cleanupAndBudget(method);
        }
        System.out.println("PASS production RuntimeServices payment message sharing: both exact 3180 targets, both install/close orders, independent subscriptions, host once, host/module failures, argument restoration, duplicate/unreviewed refusal, install rollback, late callbacks, unhook failure/retry, budget rejection and 20 reopen cycles per target; API102 proxy/host fixtures, not Android acceptance");
    }
    private static void plugins(Method method) throws Throwable {
        String[] owners={"auto_transfer","auto_redpacket","script_plugins"};
        for (int[] order:new int[][]{{0,1,2},{2,0,1},{1,2,0},{2,1,0},{0,2,1},{1,0,2}}) {
            for(int cycle=0;cycle<20;cycle++) {
                var errors=new ArrayList<Throwable>();
                try(var resources=new RuntimeServices(RuntimeHookChecks.api(),errors::add)) {
                    var counts=new AtomicInteger[]{new AtomicInteger(),new AtomicInteger(),new AtomicInteger()};
                    AutoCloseable[] handles=new AutoCloseable[3];
                    for(int index:order)handles[index]=resources.modify(method,owners[index],call -> {counts[index].incrementAndGet();return call.proceed();});
                    check(RuntimeHookChecks.hooks.size()==1);
                    var host=new AtomicInteger();invoke(method,host,null);
                    check(host.get()==1 && counts[0].get()==1 && counts[1].get()==1 && counts[2].get()==1);
                    handles[2].close();invoke(method,host,null);
                    check(host.get()==2 && counts[2].get()==1 && counts[0].get()==2 && counts[1].get()==2);
                    handles[order[0]].close();handles[order[1]].close();handles[order[2]].close();
                    check(RuntimeHookChecks.hooks.isEmpty() && errors.isEmpty());
                }
            }
        }
        System.out.println("PASS script/redpacket/transfer production message adapter: six install orders, independent plugin close, 20 cycles each, one physical target and host-once");
    }
    private static void failures(Method method) throws Throwable {
        for (boolean after : new boolean[]{false, true}) {
            var errors = new ArrayList<Throwable>();
            try (var resources = new RuntimeServices(RuntimeHookChecks.api(), errors::add)) {
                var observed = new AtomicInteger();
                try (var a = resources.modify(method, "auto_transfer", call -> {
                    if (after) call.proceed(); else call.argument(0, "temporary");
                    throw new IllegalStateException();
                }); var b = resources.modify(method, "auto_redpacket", call -> {
                    check(call.argument(0) == null);
                    observed.incrementAndGet();
                    return call.proceed();
                })) {
                    var host = new AtomicInteger();
                    invoke(method, host, null);
                    check(host.get() == 1 && observed.get() == 1 && errors.size() == 1);
                }
            }
        }
        var errors = new ArrayList<Throwable>();
        try (var resources = new RuntimeServices(RuntimeHookChecks.api(), errors::add)) {
            try (var a = resources.modify(method, "auto_transfer", FeatureInvocation::proceed);
                 var b = resources.modify(method, "auto_redpacket", FeatureInvocation::proceed)) {
                var host = new AtomicInteger();
                var expected = new IllegalStateException();
                try { invoke(method, host, expected); throw new AssertionError(); }
                catch (IllegalStateException failure) { check(failure == expected); }
                check(host.get() == 1 && errors.isEmpty());
            }
        }
    }
    private static void cleanupAndBudget(Method method) throws Throwable {
        var handles = new ResourceBudget(3, 2, 2);
        var payments = new ResourceBudget(1, 1, 1);
        var hook = new java.util.concurrent.atomic.AtomicReference<FeatureInterceptor>();
        var physical = new AtomicInteger();
        var failInstall = new AtomicBoolean(true);
        var failClose = new AtomicBoolean();
        var adapter = new SharedPaymentMessages((target, callback) -> {
            if (failInstall.get()) throw new IllegalStateException();
            hook.set(callback); physical.incrementAndGet();
            return () -> { if (failClose.get()) throw new IllegalStateException(); physical.decrementAndGet(); };
        }, handles, payments, failure -> { throw new AssertionError(failure); });
        try { adapter.subscribe(method, "auto_transfer", FeatureInvocation::proceed); throw new AssertionError(); }
        catch (IllegalStateException expected) { check(handles.used() == 0 && physical.get() == 0); }
        failInstall.set(false);
        var a = adapter.subscribe(method, "auto_transfer", FeatureInvocation::proceed);
        rejected(() -> adapter.subscribe(method, "auto_transfer", FeatureInvocation::proceed));
        try { adapter.subscribe(method, "other", FeatureInvocation::proceed); throw new AssertionError(); }
        catch (IllegalArgumentException expected) { }
        try (var exhausted = payments.reserve("auto_redpacket", 1)) {
            rejected(() -> adapter.subscribe(method, "auto_redpacket", FeatureInvocation::proceed));
            check(handles.used() == 1);
        }
        var b = adapter.subscribe(method, "auto_redpacket", FeatureInvocation::proceed);
        check(physical.get() == 1 && handles.used() == 2 && payments.used() == 1);
        a.close();
        failClose.set(true);
        try { b.close(); throw new AssertionError(); }
        catch (IllegalStateException expected) { check(handles.used() == 1 && payments.used() == 1 && physical.get() == 1); }
        rejected(() -> adapter.subscribe(method, "auto_transfer", FeatureInvocation::proceed));
        var host = new AtomicInteger();
        hook.get().invoke(new FeatureInvocation() {
            public Object receiver() { return null; }
            public Object argument(int index) { return null; }
            public int argumentCount() { return method.getParameterCount(); }
            public void argument(int index, Object value) { throw new AssertionError(); }
            public Object proceed() { host.incrementAndGet(); return null; }
            public Object proceedWith(Object receiver, Object[] arguments) { return proceed(); }
        });
        check(host.get() == 1);
        failClose.set(false); b.close(); b.close(); a.close();
        check(handles.used() == 0 && payments.used() == 0 && physical.get() == 0);
        for (int i = 0; i < 20; i++) {
            try (var reopened = adapter.subscribe(method, "auto_transfer", FeatureInvocation::proceed)) {
                check(handles.used() == 1 && physical.get() == 1);
            }
            check(handles.used() == 0 && physical.get() == 0);
        }
    }
    @FunctionalInterface private interface Registration { AutoCloseable open() throws Exception; }
    private static void rejected(Registration registration) throws Exception {
        try (var ignored = registration.open()) { throw new AssertionError("Expected refusal"); }
        catch (RejectedExecutionException expected) { }
    }
    private static void invoke(Method method, AtomicInteger host, RuntimeException failure) throws Throwable {
        Object[] args = new Object[method.getParameterCount()];
        if (args.length == 5) args[2] = 0;
        RuntimeHookChecks.invokeArguments(method, host, failure, Arrays.asList(args));
    }
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
}
