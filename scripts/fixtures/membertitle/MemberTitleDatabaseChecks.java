package com.nice.mm.runtime;

import android.content.ContentValues;
import com.nice.mm.core.feature.FeatureInterceptor;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/** Runs the production database sharing adapter with explicit SQLite declaration fixtures. */
public final class MemberTitleDatabaseChecks {
    private static final String TITLES = "member_title";
    private static final String PINNED = "pinned_groups";
    private static final String PAYMENT = "auto_redpacket";
    private static final String RECALL = "anti_recall";
    private static final String SNS = "sns_anti_recall";
    private static final String LEAVE = "group_leave_monitor";
    private static final String RENAME = "group_rename_monitor";
    private static final String INPUT_HINT = "input_hint";
    private static final List<String> BACKENDS = List.of("android.database.sqlite.SQLiteDatabase",
            "com.tencent.wcdb.database.SQLiteDatabase", "com.tencent.wcdb.compat.SQLiteDatabase");

    public static void main(String[] args) throws Throwable {
        List<Method> targets = new ArrayList<>();
        for (String backend : BACKENDS) {
            Class<?> type = Class.forName(backend);
            targets.add(type.getDeclaredMethod("insertWithOnConflict", String.class, String.class, ContentValues.class, int.class));
            targets.add(type.getDeclaredMethod("updateWithOnConflict", String.class, ContentValues.class, String.class, String[].class, int.class));
            targets.add(type.getDeclaredMethod("delete", String.class, String.class, String[].class));
            Method overload = type.getDeclaredMethod("delete", String.class, String.class, Object[].class);
            require(!SharedDatabaseWrites.acceptsAfter(overload, TITLES), "wrong signature rejected");
        }
        require(!SharedDatabaseWrites.acceptsAfter(MemberTitleDatabaseChecks.class.getDeclaredMethod(
                "delete", String.class, String.class, String[].class), TITLES), "wrong declaring class rejected");
        for (Method method : targets) {
            admission(method);
            for (boolean newFirst : new boolean[] {false, true}) {
                for (boolean newClosesFirst : new boolean[] {false, true}) {
                    for (int cycle = 0; cycle < 20; cycle++) coexistence(method, newFirst, newClosesFirst);
                }
            }
            inFlightClose(method);
            rollbackAndRetry(method);
            if (!method.getName().equals("delete")) {
                for (boolean first : new boolean[]{false, true})
                    for (boolean closeFirst : new boolean[]{false, true})
                        for (int cycle = 0; cycle < 20; cycle++) renameCoexistence(method, first, closeFirst);
                renameLifecycle(method);
            } else require(!SharedDatabaseWrites.acceptsAfter(method, RENAME), "rename delete rejected");
        }
        fullPhysicalPortfolio(targets);
        System.out.println("PASS production shared writes on nine targets and 720 title + 480 rename reopen sequences; pinned then title, native once, rejection, in-flight close and retry");
    }

    public int delete(String table, String where, String[] args) { return 0; }

    private static void admission(Method method) throws Throwable {
        boolean isUpdate = method.getName().equals("updateWithOnConflict");
        require(SharedDatabaseWrites.acceptsAfter(method, TITLES), "reviewed signature admitted");
        require(SharedDatabaseWrites.acceptsAfter(method, PINNED), "pinned after retained");
        require(SharedDatabaseWrites.acceptsAfter(method, INPUT_HINT), "input hint after observer admitted");
        require(!SharedDatabaseWrites.accepts(method, TITLES) && !SharedDatabaseWrites.accepts(method, PINNED),
                "read-only owners excluded from modifier path");
        require(SharedDatabaseWrites.accepts(method, PAYMENT)
                && SharedDatabaseWrites.accepts(method, RECALL) == isUpdate
                && SharedDatabaseWrites.accepts(method, SNS) == isUpdate, "existing modifier signature rules");
        Fixture fixture = new Fixture();
        refused(() -> fixture.adapter.subscribe(method, TITLES, FeatureInvocation::proceed));
        refused(() -> fixture.adapter.subscribe(method, "unexpected_owner", FeatureInvocation::proceed));
        refused(() -> fixture.adapter.after(method, "unexpected_owner", call -> { }));
        for (String modifier : List.of(PAYMENT, RECALL, SNS)) {
            refused(() -> fixture.adapter.after(method, modifier, call -> { }));
        }
        fixture.requireReleased();
    }

    private static void coexistence(Method method, boolean newFirst, boolean newClosesFirst) throws Throwable {
        Fixture fixture = new Fixture();
        List<String> trace = new ArrayList<>();
        boolean isUpdate = method.getName().equals("updateWithOnConflict");
        boolean[] block = {false};
        Object nativeResult = method.getReturnType() == long.class ? (Object) 7L : 1;
        Object replacement = new ContentValues();
        List<AutoCloseable> established = new ArrayList<>();
        Consumer<FeatureInvocation> titles = observing("titles", trace, nativeResult);
        AutoCloseable titleHandle = newFirst ? fixture.adapter.after(method, TITLES, titles) : null;
        established.add(fixture.adapter.after(method, PINNED, observing("pinned", trace, nativeResult)));
        established.add(fixture.adapter.after(method, INPUT_HINT, observing("input_hint", trace, nativeResult)));
        established.add(fixture.adapter.subscribe(method, PAYMENT, call -> {
            trace.add("payment-before");
            Object result = call.proceed();
            trace.add("payment-after");
            return result;
        }));
        if (isUpdate) {
            established.add(fixture.adapter.subscribe(method, RECALL, call -> {
                trace.add("recall");
                return block[0] ? 0 : call.proceed();
            }));
            established.add(fixture.adapter.subscribe(method, SNS, call -> {
                trace.add("sns-before");
                call.argument(1, replacement);
                Object result = call.proceed();
                trace.add("sns-after");
                return result;
            }));
        }
        if (!newFirst) titleHandle = fixture.adapter.after(method, TITLES, titles);
        refused(() -> fixture.adapter.after(method, TITLES, call -> { }));
        require(fixture.installed.size() == 1 && fixture.installs == 1, "one physical hook per target");
        int[] nativeCalls = {0};
        Host nativeWrite = call -> {
            nativeCalls[0]++;
            if (isUpdate) require(call.argument(1) == replacement, "SNS replacement reaches host");
            trace.add("host");
            return nativeResult;
        };
        require(fixture.call(method, nativeWrite).equals(nativeResult), "normal result identity");
        List<String> expected = new ArrayList<>();
        if (isUpdate) expected.addAll(List.of("recall", "sns-before"));
        expected.addAll(List.of("payment-before", "host", "input_hint", "pinned", "titles", "payment-after"));
        if (isUpdate) expected.add("sns-after");
        require(nativeCalls[0] == 1 && trace.equals(expected), "ordered observers and modifiers " + trace);
        if (isUpdate) {
            trace.clear();
            block[0] = true;
            require(fixture.call(method, nativeWrite).equals(0) && nativeCalls[0] == 1
                    && trace.equals(List.of("recall")), "recall short circuit bypasses all downstream owners");
            block[0] = false;
        }
        trace.clear();
        IllegalStateException hostFailure = new IllegalStateException("fixture host failure");
        try {
            fixture.call(method, call -> { nativeCalls[0]++; throw hostFailure; });
            throw new AssertionError("host exception swallowed");
        } catch (IllegalStateException actual) {
            require(actual == hostFailure, "preserve native failure identity");
        }
        require(nativeCalls[0] == 2 && !trace.contains("pinned") && !trace.contains("titles")
                && fixture.errors.isEmpty(), "no after observers on native failure");
        trace.clear();
        if (newClosesFirst) {
            titleHandle.close();
            fixture.call(method, nativeWrite);
            expected.remove("titles");
            require(trace.equals(expected), "existing owners remain after titles close " + trace);
            closeReverse(established);
        } else {
            closeReverse(established);
            fixture.call(method, call -> { nativeCalls[0]++; trace.add("host"); return nativeResult; });
            require(trace.equals(List.of("host", "titles")), "titles remain after existing owners close " + trace);
            titleHandle.close();
        }
        titleHandle.close();
        require(nativeCalls[0] == 3 && fixture.errors.isEmpty(), "independent closing preserves native once");
        fixture.requireReleased();
    }

    private static void renameCoexistence(Method method, boolean first, boolean closeFirst) throws Throwable {
        Fixture f = new Fixture();
        List<String> trace = new ArrayList<>();
        Object result = method.getReturnType() == long.class ? (Object) 8L : 1;
        Consumer<FeatureInvocation> observer = observing("rename", trace, result);
        AutoCloseable rename = first ? f.adapter.after(method, RENAME, observer) : null;
        List<AutoCloseable> old = new ArrayList<>();
        for (String id : List.of(TITLES, PINNED, INPUT_HINT)) old.add(f.adapter.after(method, id, call -> trace.add(id)));
        old.add(f.adapter.subscribe(method, PAYMENT, FeatureInvocation::proceed));
        old.add(f.adapter.subscribe(method, LEAVE, FeatureInvocation::proceed));
        if (method.getName().equals("updateWithOnConflict")) {
            old.add(f.adapter.subscribe(method, RECALL, FeatureInvocation::proceed));
            old.add(f.adapter.subscribe(method, SNS, FeatureInvocation::proceed));
        }
        if (!first) rename = f.adapter.after(method, RENAME, observer);
        require(f.installs == 1, "rename shares physical hook with every existing consumer");
        int[] calls = {0};
        Host host = call -> { calls[0]++; trace.add("host"); return result; };
        f.call(method, host);
        require(calls[0] == 1 && trace.equals(List.of("host", "rename", INPUT_HINT, PINNED, TITLES)), "stable reverse observer order " + trace);
        trace.clear();
        Exception failure = new Exception("native");
        try { f.call(method, call -> { throw failure; }); throw new AssertionError("host failure lost"); }
        catch (Exception actual) { require(actual == failure && trace.isEmpty(), "no rename on host failure"); }
        if (closeFirst) {
            rename.close(); trace.clear(); f.call(method, host);
            require(!trace.contains("rename") && trace.contains(TITLES), "other consumers survive rename disable");
            closeReverse(old);
        } else {
            closeReverse(old); trace.clear(); f.call(method, host);
            require(trace.equals(List.of("host", "rename")), "rename survives other consumers disable");
            rename.close();
        }
        require(calls[0] == 2, "native executes once per successful call");
        f.requireReleased();
    }
    private static void renameLifecycle(Method method) throws Throwable {
        Fixture f = new Fixture();
        f.failInstall = true; fail(() -> f.adapter.after(method, RENAME, call -> { }), "install"); f.requireReleased();
        f.failInstall = false;
        AutoCloseable captured = f.adapter.after(method, RENAME, call -> { throw new AssertionError("late rename"); });
        f.call(method, call -> { captured.close(); return 1; }); f.requireReleased();
        AutoCloseable handle = f.adapter.after(method, RENAME, call -> { });
        f.failUnhook = true; fail(handle::close, "unhook");
        require(f.handles.used(RENAME) == 1, "rename failed cleanup stays charged");
        refused(() -> f.adapter.after(method, TITLES, call -> { }));
        f.failUnhook = false; handle.close(); f.requireReleased();
    }
    private static Consumer<FeatureInvocation> observing(String name, List<String> trace, Object result) {
        return call -> {
            trace.add(name);
            require(call.result() == result && call.argument(0).equals("chatroom"), "after sees actual result and table");
            require(call.receiver() != null && call.argumentCount() >= 3, "fixture invocation receiver and shape");
            readOnly(() -> call.argument(0, "must not set"));
            readOnly(call::proceed);
            readOnly(() -> call.proceedWith(call.receiver(), new Object[call.argumentCount()]));
        };
    }

    private static void inFlightClose(Method method) throws Throwable {
        Fixture fixture = new Fixture();
        List<String> trace = new ArrayList<>();
        Object nativeResult = method.getReturnType() == long.class ? (Object) 7L : 1;
        AutoCloseable titles = fixture.adapter.after(method, TITLES, observing("titles", trace, nativeResult));
        AutoCloseable pinned = fixture.adapter.after(method, PINNED, observing("pinned", trace, nativeResult));
        fixture.call(method, call -> {
            trace.add("host");
            titles.close();
            return nativeResult;
        });
        require(trace.equals(List.of("host", "pinned")), "unsubscribe during native write suppresses captured observer");
        IllegalStateException moduleFailure = new IllegalStateException("fixture observer failure");
        try (AutoCloseable broken = fixture.adapter.after(method, TITLES, call -> { throw moduleFailure; })) {
            trace.clear();
            require(fixture.call(method, call -> { trace.add("host"); return nativeResult; }) == nativeResult,
                    "observer failure preserves successful result");
            require(trace.equals(List.of("host", "pinned")) && fixture.errors.equals(List.of(moduleFailure)),
                    "observer failure isolated with no repeated native call");
        }
        pinned.close();
        fixture.errors.clear();
        trace.clear();
        try (AutoCloseable live = fixture.adapter.after(method, TITLES, observing("titles", trace, nativeResult));
             AutoCloseable broken = fixture.adapter.after(method, PINNED, call -> { throw moduleFailure; })) {
            require(fixture.call(method, call -> { trace.add("host"); return nativeResult; }) == nativeResult,
                    "older observer failure preserves successful result");
            require(trace.equals(List.of("host", "titles")) && fixture.errors.equals(List.of(moduleFailure)),
                    "older observer failure does not suppress later titles notification");
        }
        fixture.requireReleased();
    }

    private static void rollbackAndRetry(Method method) throws Throwable {
        Fixture fixture = new Fixture();
        fixture.failInstall = true;
        fail(() -> fixture.adapter.after(method, TITLES, call -> { }), "install");
        fixture.requireReleased();
        fixture.failInstall = false;
        AutoCloseable lease = fixture.adapter.after(method, TITLES, call -> { throw new AssertionError("retired observer"); });
        fixture.failUnhook = true;
        fail(lease::close, "unhook");
        require(fixture.installed.size() == 1 && fixture.handles.used(TITLES) == 1,
                "failed cleanup retains physical hook and same owner's quota");
        refused(() -> fixture.adapter.after(method, PINNED, call -> { }));
        refused(() -> fixture.adapter.subscribe(method, PAYMENT, FeatureInvocation::proceed));
        var trace = new ArrayList<String>();
        fixture.call(method, call -> { trace.add("host"); return null; });
        require(trace.equals(List.of("host")) && fixture.errors.isEmpty(), "quarantined hook bypasses disabled owner");
        fixture.failUnhook = false;
        lease.close();
        lease.close();
        fixture.requireReleased();
        try (var reopened = fixture.adapter.after(method, TITLES, call -> { })) {
            require(fixture.installed.size() == 1, "successful reopen after cleanup retry");
        }
        fixture.requireReleased();
    }

    private static void fullPhysicalPortfolio(List<Method> targets) throws Exception {
        Fixture fixture = new Fixture();
        var handles = new ArrayList<AutoCloseable>();
        for (Method method : targets) {
            if (!method.getName().equals("delete")) handles.add(fixture.adapter.after(method, RENAME, call -> { }));
            handles.add(fixture.adapter.after(method, TITLES, call -> { }));
            handles.add(fixture.adapter.after(method, PINNED, call -> { }));
            handles.add(fixture.adapter.after(method, INPUT_HINT, call -> { }));
            handles.add(fixture.adapter.subscribe(method, PAYMENT, FeatureInvocation::proceed));
            handles.add(fixture.adapter.subscribe(method, LEAVE, FeatureInvocation::proceed));
        }
        require(fixture.installed.size() == 9 && fixture.installs == 9, "existing physical target ceiling unchanged");
        require(fixture.handles.used(TITLES) == 9 && fixture.handles.used(INPUT_HINT) == 9 && fixture.paymentTargets.used() == 9,
                "only payment subscriptions charge payment target partition");
        closeReverse(handles);
        fixture.requireReleased();
    }

    private static final class Fixture {
        final Map<Executable, FeatureInterceptor> installed = new HashMap<>();
        final ResourceBudget handles = new ResourceBudget(Map.of(LEAVE, 9L, TITLES, 9L, PINNED, 9L, INPUT_HINT, 9L, RENAME, 6L, PAYMENT, 9L, RECALL, 3L, SNS, 3L));
        final ResourceBudget paymentTargets = new ResourceBudget(Map.of(PAYMENT, 9L));
        final List<Throwable> errors = new ArrayList<>();
        final SharedDatabaseWrites adapter = new SharedDatabaseWrites(this::install, handles, paymentTargets, errors::add);
        int installs;
        boolean failInstall;
        boolean failUnhook;

        AutoCloseable install(Executable method, FeatureInterceptor callback) {
            if (failInstall) throw new IllegalStateException("install");
            require(installed.putIfAbsent(method, callback) == null, "duplicate physical hook");
            installs++;
            return () -> {
                if (failUnhook) throw new IllegalStateException("unhook");
                require(installed.remove(method, callback), "wrong physical unhook target");
            };
        }

        Object call(Method target, Host host) throws Throwable {
            Object receiver = target.getDeclaringClass().getConstructor().newInstance();
            Object[] args = switch (target.getName()) {
                case "insertWithOnConflict" -> new Object[] {"chatroom", null, new ContentValues(), 0};
                case "updateWithOnConflict" -> new Object[] {"chatroom", new ContentValues(), "chatroomname=?", new String[] {"1@chatroom"}, 0};
                case "delete" -> new Object[] {"chatroom", "chatroomname=?", new String[] {"1@chatroom"}};
                default -> throw new AssertionError(target);
            };
            return installed.get(target).invoke(new FeatureInvocation() {
                public Object receiver() { return receiver; }
                public Object argument(int index) { return args[index]; }
                public int argumentCount() { return args.length; }
                public void argument(int index, Object value) { args[index] = value; }
                public Object proceed() throws Throwable { return host.run(this); }
                public Object proceedWith(Object nextReceiver, Object[] next) { throw new AssertionError("unexpected replacement"); }
            });
        }

        void requireReleased() {
            require(installed.isEmpty() && handles.used() == 0 && paymentTargets.used() == 0, "all leases returned");
        }
    }

    private static void closeReverse(List<AutoCloseable> handles) throws Exception {
        Collections.reverse(handles);
        for (AutoCloseable handle : handles) handle.close();
    }

    private static void require(boolean condition, String invariant) {
        if (!condition) throw new AssertionError(invariant);
    }

    private static void readOnly(Work operation) {
        try { operation.run(); }
        catch (UnsupportedOperationException expected) { return; }
        catch (Throwable failure) { throw new AssertionError(failure); }
        throw new AssertionError("observer received a modifiable invocation");
    }

    private static void refused(Work operation) throws Throwable {
        try { operation.run(); }
        catch (IllegalArgumentException | RejectedExecutionException expected) { return; }
        throw new AssertionError("invalid registration was allowed");
    }

    private static void fail(Work operation, String message) throws Throwable {
        try { operation.run(); }
        catch (IllegalStateException expected) {
            require(expected.getMessage().equals(message), "wrong lifecycle failure");
            return;
        }
        throw new AssertionError("expected lifecycle failure " + message);
    }

    @FunctionalInterface private interface Work { void run() throws Throwable; }
    @FunctionalInterface private interface Host { Object run(FeatureInvocation call) throws Throwable; }

    private MemberTitleDatabaseChecks() { }
}
