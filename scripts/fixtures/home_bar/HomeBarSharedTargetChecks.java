package com.nice.mm.runtime;

import androidx.fragment.app.FragmentActivity;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.runtime.host.HostDomains;
import com.tencent.mm.ui.LauncherUIBottomTabView;
import com.tencent.mm.ui.MainTabUI;
import com.tencent.mm.ui.MainTabUI$TabsAdapter;
import com.tencent.mm.ui.conversation.ConversationListView;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/** Exact shared home-bar targets through production RuntimeServices/SharedChatBindings. */
public final class HomeBarSharedTargetChecks {
    private static final String HOME = "floating_home_bar";
    private static final String IMMERSIVE = "four_page_immersive";
    private static final String PINNED = "pinned_groups";
    private static final Map<Executable, XposedInterface.Hooker> HOOKS = new LinkedHashMap<>();
    private static boolean failNextUnhook;

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static Object proxy(Class<?> type, java.lang.reflect.InvocationHandler handler) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler);
    }
    private static XposedInterface api() {
        return (XposedInterface) proxy(XposedInterface.class, (self, method, args) -> {
            if (!method.getName().equals("hook")) throw new AssertionError("Unexpected API call " + method);
            Executable target = (Executable) args[0];
            return proxy(XposedInterface.HookBuilder.class, (builder, operation, values) -> {
                if (!operation.getName().equals("intercept")) return builder;
                check(!HOOKS.containsKey(target), "One physical hook per exact executable");
                HOOKS.put(target, (XposedInterface.Hooker) values[0]);
                return proxy(XposedInterface.HookHandle.class, (handle, event, ignored) -> {
                    if (event.getName().equals("unhook")) {
                        if (failNextUnhook) { failNextUnhook = false; throw new IllegalStateException("home-bar unhook fixture"); }
                        HOOKS.remove(target);
                    }
                    if (event.getName().equals("getExecutable")) return target;
                    return null;
                });
            });
        });
    }
    private static Method method(Class<?> owner, String name, Class<?>... parameters) throws Exception {
        return owner.getDeclaredMethod(name, parameters);
    }
    private static void accepts(Method method, String owner, boolean expected) {
        check(SharedHomeBarTargets.accepts(method, owner) == expected,
                "Exact target/owner policy " + method + " owner=" + owner);
    }
    private static Object dispatch(Method target, Object receiver, Runnable host, List<String> calls) throws Throwable {
        XposedInterface.Hooker hooker = HOOKS.get(target);
        check(hooker != null, "Physical adapter installed for " + target);
        int[] hostCalls = {0};
        XposedInterface.Chain chain = (XposedInterface.Chain) proxy(XposedInterface.Chain.class, (self, method, args) -> {
            return switch (method.getName()) {
                case "getThisObject" -> receiver;
                case "getArgs" -> List.of();
                case "proceed", "proceedWith" -> {
                    check(++hostCalls[0] == 1, "Host body executes no more than once");
                    host.run();
                    yield null;
                }
                default -> throw new AssertionError("Unexpected chain call " + method);
            };
        });
        Object result = hooker.intercept(chain);
        calls.add("host=" + hostCalls[0]);
        check(hostCalls[0] == 1, "Host body executes exactly once");
        return result;
    }
    private static long used(RuntimeServices services, String field, String owner) throws Exception {
        var member = RuntimeServices.class.getDeclaredField(field);
        member.setAccessible(true);
        return ((com.nice.mm.core.lifecycle.ResourceBudget) member.get(services)).used(owner);
    }

    private static void exactContracts() throws Exception {
        Method change = method(MainTabUI.class, "a", int.class);
        Method selected = method(MainTabUI$TabsAdapter.class, "onPageSelected", int.class);
        Method scroll = method(ConversationListView.class, "onScroll", android.widget.AbsListView.class,
                int.class, int.class, int.class);
        accepts(change, HOME, true); accepts(change, IMMERSIVE, true); accepts(change, PINNED, false);
        accepts(selected, HOME, true); accepts(selected, IMMERSIVE, true); accepts(selected, PINNED, false);
        accepts(scroll, HOME, true); accepts(scroll, PINNED, true); accepts(scroll, IMMERSIVE, false);
        for (Method frost : List.of(
                method(com.tencent.mm.ui.FrostedContentView.class, "getFrostedEnabled"),
                method(com.tencent.mm.ui.FrostedContentView.class, "setFrostedEnabled", boolean.class))) {
            accepts(frost, HOME, true); accepts(frost, IMMERSIVE, true); accepts(frost, PINNED, false);
        }
        accepts(method(com.tencent.mm.ui.FrostedContentView.class, "a", boolean.class, int.class, float.class),
                IMMERSIVE, false);
        accepts(method(MainTabUI.class, "a", int.class, boolean.class), HOME, false);
        accepts(method(MainTabUI.class, "a", long.class), HOME, false);
        accepts(method(ConversationListView.class, "onScroll", android.view.View.class,
                int.class, int.class, int.class), PINNED, false);
        accepts(method(MainTabUI$TabsAdapter.class, "onPageSelected", long.class), HOME, false);
        check(MainTabUI$TabsAdapter.class.getSuperclass().getName().equals("androidx.fragment.app.e2"),
                "Host adapter fixture retains the 3180 FragmentStatePagerAdapter declaration");
    }

    private static void sharedDispatchAndIsolation(Method target, String firstOwner, String secondOwner,
                                                   Object receiver, Runnable host) throws Throwable {
        HOOKS.clear();
        try (RuntimeServices services = new RuntimeServices(api(), failure -> { throw new AssertionError(failure); })) {
            List<String> events = new ArrayList<>();
            AutoCloseable first = services.modify(target, firstOwner, call -> {
                events.add(firstOwner); return call.proceed();
            });
            AutoCloseable second = services.modify(target, secondOwner, call -> {
                events.add(secondOwner); return call.proceed();
            });
            check(HOOKS.size() == 1, "Actual shared target manager uses one native hook");
            check(used(services, "handles", firstOwner) == 1 && used(services, "handles", secondOwner) == 1,
                    "Each owner pays its own subscription");
            dispatch(target, receiver, host, new ArrayList<>());
            List<String> expected = new ArrayList<>(List.of(firstOwner, secondOwner));
            expected.sort(java.util.Comparator.comparingInt(owner -> switch (owner) {
                case HOME -> 0;
                case PINNED -> 1;
                case IMMERSIVE -> 2;
                default -> 3;
            }));
            check(events.equals(expected), "Shared callbacks use production owner order: " + events + " expected " + expected);
            first.close();
            check(HOOKS.size() == 1, "Closing the first owner preserves the surviving physical hook");
            events.clear();
            dispatch(target, receiver, host, new ArrayList<>());
            check(events.equals(List.of(secondOwner)), "Remaining owner is unaffected by peer cleanup");
            second.close();
            check(HOOKS.isEmpty(), "Last owner removes the native hook");
            check(used(services, "handles", firstOwner) == 0 && used(services, "handles", secondOwner) == 0
                    && used(services, "handles", "home_bar_sharing") == 0,
                    "All subscriber and physical adapter charges return");
            for (int cycle = 0; cycle < 20; cycle++) {
                first = services.modify(target, firstOwner, FeatureInvocation::proceed);
                second = services.modify(target, secondOwner, FeatureInvocation::proceed);
                first.close(); second.close();
                check(HOOKS.isEmpty(), "Shared physical target fully retires at cycle " + cycle);
            }
        }
    }

    private static void rejectedEntrancesAndRetry(Method target) throws Exception {
        HOOKS.clear();
        try (RuntimeServices services = new RuntimeServices(api(), ignored -> { })) {
            AutoCloseable owner = services.modify(target, HOME, FeatureInvocation::proceed);
            try { services.modify(target, HOME, FeatureInvocation::proceed); throw new AssertionError("Duplicate owner accepted"); }
            catch (java.util.concurrent.RejectedExecutionException expected) { }
            try { services.modify(target, PINNED, FeatureInvocation::proceed); throw new AssertionError("Unlisted owner accepted"); }
            catch (java.util.concurrent.RejectedExecutionException expected) { }
            try { services.after(target, HOME, ignored -> { }); throw new AssertionError("after bypassed target policy"); }
            catch (RuntimeException expected) { }
            try { services.observe(target, HOME, ignored -> { }); throw new AssertionError("observe bypassed target policy"); }
            catch (RuntimeException expected) { }
            try { services.exclusiveModification(target, "unreviewed_owner", FeatureInvocation::proceed); throw new AssertionError("exclusive bypassed target policy"); }
            catch (RuntimeException expected) { }
            failNextUnhook = true;
            try { owner.close(); throw new AssertionError("Expected failed native unhook"); }
            catch (IllegalStateException expected) { }
            check(HOOKS.size() == 1 && used(services, "handles", HOME) == 1
                    && used(services, "handles", "home_bar_sharing") == 1,
                    "Failed final unhook retains callback and physical adapter charges");
            try { services.modify(target, IMMERSIVE, FeatureInvocation::proceed); throw new AssertionError("Replacement bypassed pending unhook"); }
            catch (java.util.concurrent.RejectedExecutionException expected) { }
            owner.close(); owner.close();
            check(HOOKS.isEmpty() && used(services, "handles", HOME) == 0
                    && used(services, "handles", "home_bar_sharing") == 0,
                    "Same retiring owner can explicitly retry cleanup without double charge");
        }
    }

    public static void main(String[] args) throws Throwable {
        exactContracts();
        Method change = method(MainTabUI.class, "a", int.class);
        Method selected = method(MainTabUI$TabsAdapter.class, "onPageSelected", int.class);
        Method scroll = method(ConversationListView.class, "onScroll", android.widget.AbsListView.class,
                int.class, int.class, int.class);
        sharedDispatchAndIsolation(change, IMMERSIVE, HOME, new MainTabUI(new com.tencent.mm.ui.MMFragmentActivity()), () -> { });
        sharedDispatchAndIsolation(selected, IMMERSIVE, HOME, new MainTabUI$TabsAdapter(
                new MainTabUI(new com.tencent.mm.ui.MMFragmentActivity()), new FragmentActivity(),
                new com.tencent.mm.ui.mogic.WxViewPager(new com.tencent.mm.ui.MMFragmentActivity())), () -> { });
        sharedDispatchAndIsolation(scroll, PINNED, HOME, new ConversationListView(new com.tencent.mm.ui.MMFragmentActivity()), () -> { });
        rejectedEntrancesAndRetry(change);
        rejectedEntrancesAndRetry(method(com.tencent.mm.ui.FrostedContentView.class, "getFrostedEnabled"));
        rejectedEntrancesAndRetry(method(com.tencent.mm.ui.FrostedContentView.class, "setFrostedEnabled", boolean.class));
        System.out.println("PASS production SharedHomeBarTargets/RuntimeServices: exact common target-owner contracts, one physical hook, per-owner charges, independent close, 20 reopen cycles, all management-entry conflicts, failed unhook retained/retried");
    }
    private HomeBarSharedTargetChecks() { }
}
