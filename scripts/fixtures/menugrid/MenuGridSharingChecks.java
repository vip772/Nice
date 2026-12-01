package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureInterceptor;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Production sharing predicate/order/manager; Android declarations and native installation are doubles. */
public final class MenuGridSharingChecks {
    private static final String GRID = "message_menu_grid";
    private static final List<String> MENU_OWNERS = List.of("message_forward", "script_plugins", "conversation_analysis", "edit_message");
    private static int assertions;
    private MenuGridSharingChecks() { }
    private static void check(boolean value, String message) {
        assertions++; if (!value) throw new AssertionError(message);
    }
    @FunctionalInterface private interface Action { void run() throws Throwable; }
    private static void reject(Action action, String message) throws Throwable {
        try { action.run(); }
        catch (IllegalArgumentException | java.util.concurrent.RejectedExecutionException expected) { assertions++; return; }
        throw new AssertionError(message);
    }
    private static final class Native implements SharedChatBindings.Installer {
        final Map<Executable,FeatureInterceptor> hooks = new HashMap<>();
        boolean failInstall, failClose;
        int installed, closed;
        @Override public AutoCloseable install(Executable method, FeatureInterceptor callback) {
            if (failInstall) throw new IllegalStateException("Fixture native install failed");
            check(hooks.putIfAbsent(method, callback) == null, "One physical hook per target"); installed++;
            return () -> {
                if (failClose) throw new IllegalStateException("Fixture native unhook failed");
                hooks.remove(method); closed++;
            };
        }
        Object invoke(Method method, Object receiver, List<String> trace, Throwable failure) throws Throwable {
            FeatureInvocation call = new FeatureInvocation() {
                boolean proceeded;
                final Object[] args = {new kj5.i4(), new android.view.View(), null};
                @Override public Object receiver() { return receiver; }
                @Override public Object argument(int i) { return args[i]; }
                @Override public int argumentCount() { return args.length; }
                @Override public void argument(int i, Object value) { args[i] = value; }
                @Override public Object proceed() throws Throwable {
                    check(!proceeded, "Native menu creation at most once"); proceeded = true;
                    trace.add("native"); if (failure != null) throw failure; return null;
                }
                @Override public Object proceedWith(Object target, Object[] values) throws Throwable {
                    check(target == receiver && values.length == args.length, "Original receiver and signature");
                    System.arraycopy(values, 0, args, 0, args.length); return proceed();
                }
            };
            FeatureInterceptor hook = hooks.get(method);
            return hook == null ? call.proceed() : hook.invoke(call);
        }
    }
    private static ResourceBudget handles(long grid) {
        Map<String,Long> limits = new HashMap<>(); limits.put(GRID, grid);
        MENU_OWNERS.forEach(id -> limits.put(id, 2L));
        return new ResourceBudget(limits);
    }
    private static SharedChatBindings manager(Native physical, ResourceBudget handles, List<Throwable> errors) {
        return new SharedChatBindings(physical, handles, errors::add, SharedForwardTargets::accepts, 8,
                SharedForwardTargets::order);
    }
    private static Method create() throws Exception {
        return com.tencent.mm.ui.chatting.viewitems.o0.class.getDeclaredMethod("a", kj5.i4.class,
                android.view.View.class, android.view.ContextMenu.ContextMenuInfo.class);
    }
    private static void contracts(Method create) throws Exception {
        Method click = com.tencent.mm.ui.chatting.viewitems.r0.class.getDeclaredMethod("onMMMenuItemSelected", android.view.MenuItem.class, int.class);
        Method done = com.tencent.mm.ui.transmit.MsgRetransmitUI.class.getDeclaredMethod("i7", String.class);
        check(SharedForwardTargets.accepts(create, GRID), "Grid shares only the reviewed menu-creation declaration");
        check(!SharedForwardTargets.accepts(click, GRID) && !SharedForwardTargets.accepts(done, GRID), "Grid does not gain click/send-completion permissions");
        check(!SharedForwardTargets.accepts(create, "unreviewed_feature"), "Unknown owners reject");
        for (String owner : MENU_OWNERS) check(SharedForwardTargets.accepts(create, owner), "Existing create consumer retained: " + owner);
        check(SharedForwardTargets.accepts(click, "message_forward") && SharedForwardTargets.accepts(done, "swipe_quote"), "Existing click/completion permissions retained");
        check(!SharedForwardTargets.accepts(Other.class.getDeclaredMethod("a", kj5.i4.class, android.view.View.class,
                android.view.ContextMenu.ContextMenuInfo.class), GRID), "Same spelling on another declaration is not accepted");
        for (String owner : MENU_OWNERS) {
            check(SharedForwardTargets.order(create, GRID) < SharedForwardTargets.order(create, owner), "Grid captures after every existing consumer");
            check(SharedForwardTargets.order(create, owner) == SharedChatBindings.order(owner), "Existing consumer order retained");
        }
        check(SharedForwardTargets.order(click, GRID) == SharedChatBindings.order(GRID)
                && SharedForwardTargets.order(done, "message_forward") == SharedChatBindings.order("message_forward"),
                "Local create ordering does not change unrelated targets");
    }
    public static final class Other {
        public void a(kj5.i4 menu, android.view.View anchor, android.view.ContextMenu.ContextMenuInfo info) { }
    }
    private static void coexistence(Method target) throws Throwable {
        for (String other : MENU_OWNERS) for (boolean gridFirst : new boolean[]{false, true})
            for (boolean closeGridFirst : new boolean[]{false, true}) {
                Native physical = new Native(); ResourceBudget budget = handles(2); List<Throwable> errors = new ArrayList<>();
                SharedChatBindings manager = manager(physical, budget, errors);
                List<String> trace = new ArrayList<>();
                FeatureInterceptor grid = call -> { trace.add("grid-before"); Object result = call.proceed(); trace.add("grid-after"); return result; };
                FeatureInterceptor peer = call -> { trace.add("peer-before"); Object result = call.proceed(); trace.add("peer-after"); return result; };
                AutoCloseable first = manager.subscribe(target, gridFirst ? GRID : other, gridFirst ? grid : peer);
                AutoCloseable second = manager.subscribe(target, gridFirst ? other : GRID, gridFirst ? peer : grid);
                AutoCloseable gridLease = gridFirst ? first : second, peerLease = gridFirst ? second : first;
                check(physical.installed == 1 && budget.used() == 2, "One physical target, separate subscriptions");
                physical.invoke(target, new com.tencent.mm.ui.chatting.viewitems.o0(), trace, null);
                check(trace.equals(List.of("grid-before", "peer-before", "native", "peer-after", "grid-after")), "Stable wrapper and final-capture order for " + other);
                trace.clear(); Throwable expected = new IllegalStateException("Fixture native failure");
                try { physical.invoke(target, new com.tencent.mm.ui.chatting.viewitems.o0(), trace, expected); throw new AssertionError("Native failure swallowed"); }
                catch (Throwable actual) { check(actual == expected, "Exact native exception propagated"); }
                check(trace.equals(List.of("grid-before", "peer-before", "native")), "No successful post processing after host failure");
                (closeGridFirst ? gridLease : peerLease).close();
                check(physical.closed == 0 && budget.used() == 1, "Closing either owner retains the surviving physical hook");
                trace.clear(); physical.invoke(target, new com.tencent.mm.ui.chatting.viewitems.o0(), trace, null);
                check(trace.equals(closeGridFirst ? List.of("peer-before", "native", "peer-after")
                        : List.of("grid-before", "native", "grid-after")), "Surviving owner remains functional");
                (closeGridFirst ? peerLease : gridLease).close();
                check(physical.hooks.isEmpty() && physical.closed == 1 && budget.used() == 0 && errors.isEmpty(), "Final close releases exactly this pair");
            }
    }
    private static void failuresAndCycles(Method target) throws Throwable {
        Native physical = new Native(); ResourceBudget budget = handles(1); List<Throwable> errors = new ArrayList<>();
        SharedChatBindings manager = manager(physical, budget, errors);
        physical.failInstall = true;
        try { manager.subscribe(target, GRID, FeatureInvocation::proceed); throw new AssertionError("Install failure expected"); }
        catch (IllegalStateException expected) { check(budget.used() == 0 && physical.hooks.isEmpty(), "Failed installation rolls back its permit"); }
        physical.failInstall = false;
        for (int round = 0; round < 20; round++) {
            AutoCloseable grid = manager.subscribe(target, GRID, FeatureInvocation::proceed);
            AutoCloseable peer = manager.subscribe(target, "message_forward", FeatureInvocation::proceed);
            reject(() -> manager.subscribe(target, GRID, FeatureInvocation::proceed), "A second grid subscription exceeded its quota");
            check(budget.used() == 2, "Rejected duplicate has no retained reservation");
            peer.close(); physical.failClose = true;
            try { grid.close(); throw new AssertionError("Unhook failure expected"); }
            catch (IllegalStateException expected) { check(budget.used() == 1 && physical.hooks.size() == 1, "Failed last unhook retains permit and target"); }
            reject(() -> manager.subscribe(target, "message_forward", FeatureInvocation::proceed), "Closing target must refuse reopening");
            List<String> trace = new ArrayList<>();
            physical.invoke(target, new com.tencent.mm.ui.chatting.viewitems.o0(), trace, null);
            check(trace.equals(List.of("native")), "Failed-unhook stale callback has become native passthrough");
            physical.failClose = false; grid.close(); grid.close();
            check(physical.hooks.isEmpty() && budget.used() == 0, "Retry and repeated close release once");
        }
        check(errors.isEmpty(), "Only host/setup failures were injected, no swallowed module failures");
    }
    public static void main(String[] args) throws Throwable {
        Method target = create(); contracts(target); coexistence(target); failuresAndCycles(target);
        System.out.println("PASS message-menu-grid sharing: " + assertions + " assertions; all four existing create consumers, both installation/close orders, native-once/error, admission, rollback, failed-unhook retention/retry and 20 cycles; no ART");
    }
}
