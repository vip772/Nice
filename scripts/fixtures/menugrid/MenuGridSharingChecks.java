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
    private static final String SPECIFIED = "mention_extension";
    private static final List<String> MENU_OWNERS = List.of("message_forward", "script_plugins",
            "conversation_analysis", "edit_message", "voice_preview", "voice_panel", SPECIFIED);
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
            Object menu = method.getParameterTypes()[0] == ak5.h4.class ? new ak5.h4() : new kj5.i4();
            return invoke(method, receiver, trace, failure, menu, new android.view.View(), null);
        }
        Object invoke(Method method, Object receiver, List<String> trace, Throwable failure, Object... args) throws Throwable {
            FeatureInvocation call = new FeatureInvocation() {
                boolean proceeded;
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
        for (String owner : MENU_OWNERS) {
            check(SharedForwardTargets.accepts(create, owner) && SharedForwardTargets.accepts(click, owner),
                    "Exact create and click contracts for " + owner);
        }
        check(!SharedForwardTargets.accepts(done, SPECIFIED), "Specified mentions do not share forward completion");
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
    private static void coexistence(Method target, List<String> owners) throws Throwable {
        for (String other : owners) for (boolean gridFirst : new boolean[]{false, true})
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
    private static void allMenuOwners(Method create) throws Throwable {
        var builder = new com.tencent.mm.ui.chatting.viewitems.o0();
        var dispatch = new com.tencent.mm.ui.chatting.viewitems.r0();
        var click = dispatch.getClass().getDeclaredMethod("onMMMenuItemSelected", android.view.MenuItem.class, int.class);
        var item = new android.view.MenuItem() { };
        for (boolean opensFirst : new boolean[]{false, true}) for (boolean closesFirst : new boolean[]{false, true}) {
            List<String> order = new ArrayList<>(MENU_OWNERS);
            order.remove(SPECIFIED);
            order.add(GRID);
            order.add(opensFirst ? 0 : order.size(), SPECIFIED);
            Native nativeHooks = new Native(); ResourceBudget budget = handles(1);
            List<Throwable> errors = new ArrayList<>();
            SharedChatBindings bindings = manager(nativeHooks, budget, errors);
            List<String> trace = new ArrayList<>();
            for (int round = 0; round < 20; round++) {
                Map<String, AutoCloseable> createOwners = new HashMap<>(), clickOwners = new HashMap<>();
                for (String owner : order) {
                    createOwners.put(owner, bindings.subscribe(create, owner, call -> {
                        Object result = call.proceed(); trace.add(owner); return result;
                    }));
                    if (owner.equals(GRID)) continue;
                    // Consumer doubles use the position argument as a distinct owner token.
                    int token = MENU_OWNERS.indexOf(owner) + 1;
                    clickOwners.put(owner, bindings.subscribe(click, owner, call -> {
                        if (!Integer.valueOf(token).equals(call.argument(1))) return call.proceed();
                        trace.add(owner); return null;
                    }));
                }
                var physicalCreate = nativeHooks.hooks.get(create);
                var physicalClick = nativeHooks.hooks.get(click);
                check(nativeHooks.hooks.size() == 2 && budget.used() == 15 && budget.used(SPECIFIED) == 2,
                        "Eight create and seven click subscribers retain two physical hooks");
                reject(() -> bindings.subscribe(create, SPECIFIED, FeatureInvocation::proceed), "Specified quota is exhausted");
                check(budget.used() == 15, "Refused lease adds no charge");
                trace.clear(); nativeHooks.invoke(create, builder, trace, null);
                check(trace.size() == 9 && trace.get(0).equals("native") && trace.get(8).equals(GRID)
                        && trace.containsAll(MENU_OWNERS), "Grid runs after every contribution; native runs once");
                clickDispatch(nativeHooks, click, dispatch, item, clickOwners, trace);
                for (String owner : order) if (owner.equals(SPECIFIED) == closesFirst) {
                    createOwners.remove(owner).close();
                    AutoCloseable lease = clickOwners.remove(owner);
                    if (lease != null) lease.close();
                }
                check(nativeHooks.hooks.get(create) == physicalCreate && nativeHooks.hooks.get(click) == physicalClick
                        && budget.used() == (closesFirst ? 13 : 2), "Remaining owners retain the same hooks and exact charges");
                trace.clear(); nativeHooks.invoke(create, builder, trace, null);
                check(trace.size() == createOwners.size() + 1 && trace.get(0).equals("native")
                        && trace.containsAll(createOwners.keySet()), "Retired owners no longer contribute");
                clickDispatch(nativeHooks, click, dispatch, item, clickOwners, trace);
                for (var lease : clickOwners.values()) lease.close();
                for (var lease : createOwners.values()) lease.close();
                check(nativeHooks.hooks.isEmpty() && budget.used() == 0 && errors.isEmpty(), "Final close releases every menu subscription");
            }
            check(nativeHooks.installed == 40 && nativeHooks.closed == 40, "Two hooks installed and removed once per cycle");
        }
    }
    private static void clickDispatch(Native nativeHooks, Method click, Object receiver, android.view.MenuItem item,
                                      Map<String, AutoCloseable> clickOwners, List<String> trace) throws Throwable {
        for (int token = 0; token <= MENU_OWNERS.size(); token++) {
            String owner = token == 0 ? "native" : MENU_OWNERS.get(token - 1);
            trace.clear(); nativeHooks.invoke(click, receiver, trace, null, item, token);
            check(trace.equals(List.of(clickOwners.containsKey(owner) ? owner : "native")), "Only the live matching owner or native handles a click");
        }
    }
    public static void main(String[] args) throws Throwable {
        Method target = create(); contracts(target); coexistence(target, MENU_OWNERS); failuresAndCycles(target); allMenuOwners(target);
        Method modern = com.tencent.mm.ui.chatting.viewitems.o0.class.getDeclaredMethod("a", ak5.h4.class,
                android.view.View.class, android.view.ContextMenu.ContextMenuInfo.class);
        for (String owner : MENU_OWNERS) check(SharedForwardTargets.accepts(modern, owner),
                "3220 accepts only reviewed creators: " + owner);
        check(!SharedForwardTargets.accepts(modern, "unreviewed_feature"), "3220 unrelated owner refused");
        coexistence(modern, MENU_OWNERS); failuresAndCycles(modern); allMenuOwners(modern);
        System.out.println("PASS message-menu-grid sharing: " + assertions + " assertions; eight create/seven click owners, 80 combined cycles per profile, both orders, admission and retry; consumer/native doubles");
    }
}
