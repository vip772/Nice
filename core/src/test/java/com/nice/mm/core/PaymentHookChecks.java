package com.nice.mm.core;
import com.nice.mm.core.feature.*;
import java.lang.reflect.Executable;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
/** Shared dispatch correctness, host failure propagation, rollback and budget reuse. */
public final class PaymentHookChecks {
    private static void check(boolean condition) { if (!condition) throw new AssertionError(); }
    public static void first() { }
    public static void second() { }
    private static final class Call implements FeatureInvocation {
        int argument;
        int proceeds;
        Throwable failure;
        final List<String> events;
        Call(List<String> events) { this.events = events; }
        public Object receiver() { return this; }
        public Object argument(int index) { return argument; }
        public int argumentCount() { return 1; }
        public void argument(int index, Object value) { argument = (Integer) value; }
        public Object proceed() throws Throwable {
            proceeds++;
            events.add("host:" + argument);
            if (failure != null) throw failure;
            return 42;
        }
        public Object proceedWith(Object receiver, Object[] args) throws Throwable { return proceed(); }
    }
    public static void main(String[] args) throws Throwable {
        Map<Executable, FeatureInterceptor> physical = new HashMap<>();
        AtomicBoolean active = new AtomicBoolean(true);
        List<Throwable> errors = new ArrayList<>();
        List<String> events = new ArrayList<>();
        var registry = new PaymentHookRegistry((method, callback) -> {
            if (physical.putIfAbsent(method, callback) != null) throw new AssertionError("Duplicate native hook");
        }, active::get, errors::add, 1, 3);
        Executable first = PaymentHookChecks.class.getMethod("first");
        Executable second = PaymentHookChecks.class.getMethod("second");
        AutoCloseable before = registry.subscribe(first, false, call -> { events.add("before"); call.argument(0, 7); });
        AutoCloseable after = registry.subscribe(first, true, call -> events.add("after"));
        AutoCloseable broken = registry.subscribe(first, false, call -> { throw new IllegalStateException("fixture"); });
        check(physical.size() == 1 && registry.callbackCount() == 3);
        Call call = new Call(events);
        check(physical.get(first).invoke(call).equals(42));
        check(events.equals(List.of("before", "host:7", "after")) && call.proceeds == 1 && errors.size() == 1);
        broken.close(); broken.close();
        events.clear();
        Call failing = new Call(events); failing.failure = new Exception("host");
        try { physical.get(first).invoke(failing); throw new AssertionError(); }
        catch (Exception expected) { check(expected == failing.failure); }
        check(events.equals(List.of("before", "host:7")) && failing.proceeds == 1);
        var failureOnly = registry.subscribeFailure(first, ignored -> { events.add("failed"); throw new IllegalStateException(); });
        events.clear();
        try { physical.get(first).invoke(failing); throw new AssertionError(); }
        catch (Exception expected) { check(expected == failing.failure); }
        check(events.equals(List.of("before", "host:7", "failed")));
        events.clear();
        physical.get(first).invoke(new Call(events));
        check(events.equals(List.of("before", "host:7", "after")));
        failureOnly.close();
        before.close(); after.close();
        check(registry.callbackCount() == 0 && registry.targetCount() == 1);
        registry.subscribe(first, false, ignored -> events.add("reopen"));
        active.set(false); events.clear();
        physical.get(first).invoke(new Call(events));
        check(events.equals(List.of("host:0")));
        registry.close(); registry.close();
        check(registry.callbackCount() == 0 && registry.targetCount() == 0);
        var rollback = new PaymentHookRegistry((method, callback) -> { throw new Exception("install"); },
                () -> true, errors::add, 1, 1);
        try { rollback.subscribe(first, false, ignored -> {}); throw new AssertionError(); }
        catch (Exception expected) { check(rollback.callbackCount() == 0 && rollback.targetCount() == 0); }
        try { rollback.requireHealthy(); throw new AssertionError(); }
        catch (RejectedExecutionException expected) { }
        rollback.close();
        for(boolean callbacks : new boolean[]{false,true}) {
            Map<Executable,FeatureInterceptor> installed=new HashMap<>();
            var saturated=new PaymentHookRegistry(installed::put,()->true,errors::add,1,callbacks?1:2);
            saturated.subscribe(first,false,ignored->events.add("partial"));
            try { saturated.subscribe(callbacks?first:second,true,ignored->{});throw new AssertionError(); }
            catch(RejectedExecutionException expected) { }
            try { saturated.requireHealthy();throw new AssertionError(); }
            catch(RejectedExecutionException expected) { }
            events.clear();installed.get(first).invoke(new Call(events));
            check(events.equals(List.of("host:0")) && saturated.callbackCount()==0);
        }
        var noLock = new PaymentHookRegistry((method, callback) -> {
            Thread close = new Thread(() -> { /* Installer metadata lookup can enter another thread. */ });
            close.start(); close.join(2000); check(!close.isAlive());
        }, () -> true, errors::add, 32, 128);
        noLock.subscribe(first, false, ignored -> {}); noLock.close();
        final PaymentHookRegistry[] race = new PaymentHookRegistry[1];
        race[0] = new PaymentHookRegistry((method, callback) -> {
            Thread close = new Thread(race[0]::close);
            close.start(); close.join(2000); check(!close.isAlive());
        }, () -> true, errors::add, 32, 128);
        try { race[0].subscribe(first, false, ignored -> {}); throw new AssertionError(); }
        catch (RejectedExecutionException expected) { check(race[0].callbackCount() == 0); }
        System.out.println("PASS: payment shared before/after, multi-component ordering, failure isolation, close and budgets");
    }
}
