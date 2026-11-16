package com.nice.mm.runtime;

import android.content.ContentValues;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.lifecycle.ResourceBudget;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.*;

/** Real API102 management and budgets; native SQLite/touch execution is an explicit JVM proxy. */
public final class PinnedGroupSharingChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    @FunctionalInterface interface Work { void run() throws Throwable; }
    private static void refused(Work work) throws Throwable {
        try { work.run(); throw new AssertionError("Expected refusal"); }
        catch (RejectedExecutionException | IllegalArgumentException expected) { }
    }
    private static Object invoke(Method method, List<Object> args, Object result,
                                 AtomicInteger calls, RuntimeException failure) throws Throwable {
        XposedInterface.Chain chain = (XposedInterface.Chain) Proxy.newProxyInstance(
                PinnedGroupSharingChecks.class.getClassLoader(), new Class<?>[]{XposedInterface.Chain.class},
                (self, operation, values) -> switch (operation.getName()) {
                    case "getThisObject" -> null;
                    case "getArgs" -> args;
                    case "getExecutable" -> method;
                    case "proceed", "proceedWith" -> {
                        calls.incrementAndGet();
                        if (failure != null) throw failure;
                        yield result;
                    }
                    default -> throw new UnsupportedOperationException();
                });
        return RuntimeHookChecks.hooks.get(method).intercept(chain);
    }
    private static void database() throws Throwable {
        for (Class<?> type : List.of(com.tencent.wcdb.database.SQLiteDatabase.class,
                com.tencent.wcdb.compat.SQLiteDatabase.class, android.database.sqlite.SQLiteDatabase.class)) {
            for (String operation : List.of("insertWithOnConflict", "updateWithOnConflict", "delete")) {
                Method method = switch (operation) {
                    case "insertWithOnConflict" -> type.getDeclaredMethod(operation, String.class, String.class, ContentValues.class, int.class);
                    case "updateWithOnConflict" -> type.getDeclaredMethod(operation, String.class, ContentValues.class, String.class, String[].class, int.class);
                    default -> type.getDeclaredMethod(operation, String.class, String.class, String[].class);
                };
                List<Object> args = operation.equals("delete") ? Arrays.asList("rconversation", "username=?", new String[]{"fixture"}) :
                        operation.equals("insertWithOnConflict") ? Arrays.asList("rconversation", null, null, 0) :
                        Arrays.asList("rconversation", null, "username=?", new String[]{"fixture"}, 0);
                Object result = operation.equals("insertWithOnConflict") ? Long.valueOf(7) : Integer.valueOf(1);
                for (boolean pinFirst : new boolean[]{true, false}) for (boolean pinClosesFirst : new boolean[]{true, false}) {
                    for (int cycle = 0; cycle < 20; cycle++) {
                        var errors = new ArrayList<Throwable>();
                        try (var services = new RuntimeServices(RuntimeHookChecks.api(), errors::add)) {
                            var events = new ArrayList<String>();
                            var calls = new AtomicInteger();
                            java.util.function.Consumer<FeatureInvocation> observer = call -> {
                                check(call.argument(0).equals("rconversation") && call.result().equals(result));
                                events.add("pinned");
                                try { call.argument(0, "forbidden"); throw new AssertionError(); }
                                catch (UnsupportedOperationException expected) { }
                                try { call.proceed(); throw new AssertionError(); }
                                catch (UnsupportedOperationException expected) { }
                                catch (Throwable failure) { throw new AssertionError(failure); }
                            };
                            com.nice.mm.core.feature.FeatureInterceptor payment = call -> {
                                events.add("payment-before"); Object value = call.proceed(); events.add("payment-after"); return value;
                            };
                            AutoCloseable pinned, pay;
                            if (pinFirst) { pinned = services.after(method, "pinned_groups", observer); pay = services.modify(method, "auto_redpacket", payment); }
                            else { pay = services.modify(method, "auto_redpacket", payment); pinned = services.after(method, "pinned_groups", observer); }
                            var block = new AtomicBoolean();
                            AutoCloseable recall = operation.equals("updateWithOnConflict") ? services.modify(method, "anti_recall", call -> block.get() ? 1 : call.proceed()) : () -> { };
                            check(RuntimeHookChecks.hooks.size() == 1);
                            check(invoke(method, args, result, calls, null).equals(result));
                            check(calls.get() == 1 && events.equals(List.of("payment-before", "pinned", "payment-after")));
                            if (operation.equals("updateWithOnConflict")) {
                                block.set(true); events.clear(); invoke(method, args, result, calls, null);
                                check(calls.get() == 1 && events.isEmpty()); block.set(false);
                            }
                            var hostFailure = new IllegalStateException("host fixture"); events.clear();
                            try { invoke(method, args, result, calls, hostFailure); throw new AssertionError(); }
                            catch (IllegalStateException actual) { check(actual == hostFailure); }
                            check(!events.contains("pinned"));
                            refused(() -> services.modify(method, "pinned_groups", FeatureInvocation::proceed));
                            refused(() -> services.exclusiveModification(method, "pinned_groups", FeatureInvocation::proceed));
                            refused(() -> services.scoped(method, "mention_extension"));
                            (pinClosesFirst ? pinned : pay).close(); events.clear();
                            invoke(method, args, result, calls, null);
                            check(events.contains("pinned") != pinClosesFirst);
                            (pinClosesFirst ? pay : pinned).close(); recall.close();
                            check(RuntimeHookChecks.hooks.isEmpty() && errors.isEmpty());
                        }
                    }
                }
            }
        }
        System.out.println("PASS nine exact database targets; 720 independent reopen/close sequences, readonly observation, recall short circuit, native once and exception identity");
    }
    private static void failures() throws Throwable {
        Method target = com.tencent.wcdb.compat.SQLiteDatabase.class.getDeclaredMethod("updateWithOnConflict", String.class, ContentValues.class, String.class, String[].class, int.class);
        try (var services = new RuntimeServices(RuntimeHookChecks.api(), ignored -> { })) {
            RuntimeHookChecks.failInstall = true;
            try { services.after(target, "pinned_groups", call -> { }); throw new AssertionError(); }
            catch (IllegalStateException expected) { check(RuntimeHookChecks.hooks.isEmpty()); }
            finally { RuntimeHookChecks.failInstall = false; }
            var lease = services.after(target, "pinned_groups", call -> { });
            RuntimeHookChecks.failUnhook = true;
            try { lease.close(); throw new AssertionError(); } catch (IllegalStateException expected) { }
            finally { RuntimeHookChecks.failUnhook = false; }
            refused(() -> services.modify(target, "auto_redpacket", FeatureInvocation::proceed));
            lease.close(); lease.close(); check(RuntimeHookChecks.hooks.isEmpty());
            Field field = RuntimeServices.class.getDeclaredField("afterSubscriptions"); field.setAccessible(true);
            var budget = (ResourceBudget) field.get(services);
            var full = budget.reserve("pinned_groups", RuntimeHookChecks.definition("pinned_groups").budget().afterTargets());
            refused(() -> services.after(target, "pinned_groups", call -> { }));
            check(RuntimeHookChecks.hooks.isEmpty()); full.close();
        }
        System.out.println("PASS database installation rollback, quota refusal, failed-unhook quarantine and retry");
    }
    private static void touch() throws Throwable {
        Method target = android.view.ViewGroup.class.getDeclaredMethod("dispatchTouchEvent", android.view.MotionEvent.class);
        for (boolean pinFirst : new boolean[]{false, true}) for (boolean pinClosesFirst : new boolean[]{false, true}) {
            for (int cycle = 0; cycle < 20; cycle++) {
                var errors = new ArrayList<Throwable>();
                try (var services = new RuntimeServices(RuntimeHookChecks.api(), errors::add)) {
                    var events = new ArrayList<String>();
                    com.nice.mm.core.feature.FeatureInterceptor pinned = call -> {
                        events.add("pin-before"); Object result = call.proceed(); events.add("pin-after"); return result;
                    };
                    com.nice.mm.core.feature.FeatureInterceptor immersive = call -> {
                        events.add("immersive-before"); Object result = call.proceed(); events.add("immersive-after"); return result;
                    };
                    AutoCloseable pin, background;
                    if (pinFirst) { pin = services.exclusiveModification(target, "pinned_groups", pinned); background = services.exclusiveModification(target, "four_page_immersive", immersive); }
                    else { background = services.exclusiveModification(target, "four_page_immersive", immersive); pin = services.exclusiveModification(target, "pinned_groups", pinned); }
                    AutoCloseable details = services.modify(target, "message_details", call -> {
                        events.add("details-before"); Object result = call.proceed(); events.add("details-after"); return result;
                    });
                    var calls = new AtomicInteger();
                    boolean result = cycle % 2 == 0;
                    check(invoke(target, Collections.singletonList(null), result, calls, null).equals(result));
                    check(calls.get() == 1 && RuntimeHookChecks.hooks.size() == 1 && events.equals(List.of(
                            "details-before", "pin-before", "immersive-before", "immersive-after", "pin-after", "details-after")));
                    (pinClosesFirst ? pin : background).close(); events.clear();
                    invoke(target, Collections.singletonList(null), false, calls, null);
                    check(events.contains("pin-before") != pinClosesFirst && calls.get() == 2);
                    (pinClosesFirst ? background : pin).close(); details.close();
                    check(RuntimeHookChecks.hooks.isEmpty() && errors.isEmpty());
                }
            }
        }
        System.out.println("PASS three-owner exact touch chain, 80 reopen cycles, stable order, native boolean result and independent closes");
    }
    private static void conversationTouch() throws Throwable {
        for (String owner : List.of("com.tencent.mm.ui.conversation.ConversationListView",
                "com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView")) {
            Method target = Class.forName(owner).getDeclaredMethod("dispatchTouchEvent", android.view.MotionEvent.class);
            for (boolean pinFirst : new boolean[]{false, true}) for (int cycle = 0; cycle < 20; cycle++) {
                try (var services = new RuntimeServices(RuntimeHookChecks.api(), failure -> { throw new AssertionError(failure); })) {
                    var events = new ArrayList<String>();
                    com.nice.mm.core.feature.FeatureInterceptor pinAction = call -> { events.add("pin"); return call.proceed(); };
                    com.nice.mm.core.feature.FeatureInterceptor background = call -> { events.add("immersive"); return call.proceed(); };
                    AutoCloseable pin, immersive;
                    if (pinFirst) { pin = services.exclusiveModification(target, "pinned_groups", pinAction); immersive = services.exclusiveModification(target, "four_page_immersive", background); }
                    else { immersive = services.exclusiveModification(target, "four_page_immersive", background); pin = services.exclusiveModification(target, "pinned_groups", pinAction); }
                    var calls = new AtomicInteger();
                    check(invoke(target, Collections.singletonList(null), false, calls, null).equals(false));
                    check(calls.get() == 1 && events.equals(List.of("pin", "immersive")) && RuntimeHookChecks.hooks.size() == 1);
                    refused(() -> services.modify(target, "message_details", FeatureInvocation::proceed));
                    pin.close(); events.clear(); invoke(target, Collections.singletonList(null), true, calls, null);
                    check(events.equals(List.of("immersive"))); immersive.close();
                    check(RuntimeHookChecks.hooks.isEmpty());
                }
            }
        }
        System.out.println("PASS both native conversation touch overrides, fixed pinned/immersive order, 80 cycles and unreviewed owner refusal");
    }
    public static void main(String[] args) throws Throwable {
        database(); failures(); touch(); conversationTouch();
        PaymentDatabaseCoexistenceChecks.run();
        check(RuntimeHookChecks.hooks.isEmpty());
    }
}
