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
import java.util.concurrent.RejectedExecutionException;

/** Production contract/manager; only Android declarations and native installation are doubles. */
public final class ChatToolbarSharingChecks {
    private static final String TOOLBAR = "chat_toolbar";
    private static final String FOOTER = "floating_chat_footer";
    private static final List<String> ATTACHED = List.of("floating_chat_header", FOOTER,
            "floating_group_statistics", "four_page_immersive", "swipe_quote", "input_hint", "me_entry_visibility", TOOLBAR);
    private static int assertions;
    private ChatToolbarSharingChecks() { }
    private static void check(boolean actual, String message) {
        assertions++;
        if (!actual) throw new AssertionError(message);
    }
    @FunctionalInterface private interface Action { void run() throws Throwable; }
    private static void reject(Action action, String message) throws Throwable {
        try { action.run(); }
        catch (IllegalArgumentException | RejectedExecutionException expected) { assertions++; return; }
        throw new AssertionError(message);
    }
    private static final class Native implements SharedChatBindings.Installer {
        final Map<Executable, FeatureInterceptor> hooks = new HashMap<>();
        int installed, removed, failInstallAt;
        boolean failClose;
        @Override public AutoCloseable install(Executable target, FeatureInterceptor callback) {
            installed++;
            if (installed == failInstallAt) throw new IllegalStateException("fixture install failure");
            check(hooks.putIfAbsent(target, callback) == null, "one physical hook for the exact target");
            return () -> {
                if (failClose) throw new IllegalStateException("fixture unhook failure");
                check(hooks.remove(target) != null, "physical unhook once"); removed++;
            };
        }
        Object invoke(Executable target, Object receiver, Object[] args, List<String> trace, Throwable failure) throws Throwable {
            FeatureInvocation nativeCall = new FeatureInvocation() {
                boolean entered;
                @Override public Object receiver() { return receiver; }
                @Override public int argumentCount() { return args.length; }
                @Override public Object argument(int i) { return args[i]; }
                @Override public void argument(int i, Object value) { args[i] = value; }
                @Override public Object proceed() throws Throwable {
                    check(!entered, "host executes at most once"); entered = true;
                    trace.add("host"); if (failure != null) throw failure; return receiver;
                }
                @Override public Object proceedWith(Object instance, Object[] values) throws Throwable {
                    check(instance == receiver && values.length == args.length, "receiver/signature identity");
                    System.arraycopy(values, 0, args, 0, args.length); return proceed();
                }
            };
            var callback = hooks.get(target);
            return callback == null ? nativeCall.proceed() : callback.invoke(nativeCall);
        }
    }
    private static ResourceBudget budget(long toolbar) {
        Map<String, Long> limits = new HashMap<>(); limits.put(TOOLBAR, toolbar);
        for (String owner : ATTACHED) if (!owner.equals(TOOLBAR)) limits.put(owner, 8L);
        return new ResourceBudget(limits);
    }
    private static SharedChatBindings manager(Native hooks, ResourceBudget budget, List<Throwable> errors) {
        return new SharedChatBindings(hooks, budget, errors::add, SharedFloatingTargets::accepts,
                SharedFloatingTargets.CAPACITY, SharedFloatingTargets::order);
    }
    private static FeatureInterceptor trace(String owner, List<String> trace) {
        return call -> {
            trace.add(owner + ":before"); Object result = call.proceed();
            trace.add(owner + ":after"); return result;
        };
    }
    public static final class WrongFooter {
        public WrongFooter(android.content.Context c, android.util.AttributeSet a) { }
        public void onAttachedToWindow() { }
    }
    private static Executable[] constructors() throws Exception {
        Class<?> owner = com.tencent.mm.pluginsdk.ui.chat.ChatFooter.class;
        return new Executable[]{owner.getDeclaredConstructor(android.content.Context.class, android.util.AttributeSet.class),
                owner.getDeclaredConstructor(android.content.Context.class, android.util.AttributeSet.class, int.class)};
    }
    private static Object[] arguments(Executable target) {
        return target.getParameterCount() == 2 ? new Object[]{new android.content.Context(), null}
                : new Object[]{new android.content.Context(), null, 0};
    }
    private static void contracts(Executable[] targets) throws Exception {
        for (Executable target : targets) {
            check(SharedFloatingTargets.accepts(target, TOOLBAR), "toolbar exact constructor accepted");
            check(SharedFloatingTargets.accepts(target, FOOTER), "existing footer constructor accepted");
            check(!SharedFloatingTargets.accepts(target, "unknown"), "unknown constructor owner rejected");
            for (String owner : ATTACHED) if (!owner.equals(FOOTER) && !owner.equals(TOOLBAR))
                check(!SharedFloatingTargets.accepts(target, owner), "constructor permission not broadened to " + owner);
            check(SharedFloatingTargets.order(target, FOOTER) < SharedFloatingTargets.order(target, TOOLBAR),
                    "existing floating-footer wrapper retains priority");
        }
        check(!SharedFloatingTargets.accepts(WrongFooter.class.getDeclaredConstructor(android.content.Context.class,
                android.util.AttributeSet.class), TOOLBAR), "lookalike constructor rejected");
        check(!SharedFloatingTargets.accepts(com.tencent.mm.pluginsdk.ui.chat.ChatFooter.class
                .getDeclaredConstructor(android.content.Context.class), TOOLBAR), "other overload rejected");
        Method attached = com.tencent.mm.pluginsdk.ui.chat.ChatFooter.class.getDeclaredMethod("onAttachedToWindow");
        for (String owner : ATTACHED) check(SharedFloatingTargets.accepts(attached, owner), "existing attached owner " + owner);
        check(SharedFloatingTargets.accepts(attached, TOOLBAR), "toolbar recovery gains only exact native attached permission");
        check(SharedFloatingTargets.order(attached, "me_entry_visibility") == -1, "entry restoration remains outermost");
        for (String owner : ATTACHED) if (!owner.equals("me_entry_visibility"))
            check(SharedFloatingTargets.order(attached, owner) == SharedChatBindings.order(owner), "existing attached order " + owner);
        Method layout = com.tencent.mm.ui.KeyboardLinearLayout.class.getDeclaredMethod("onLayout", boolean.class,
                int.class, int.class, int.class, int.class);
        Method insets = com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout.class.getDeclaredMethod("fitSystemWindows", android.graphics.Rect.class);
        for (String owner : List.of("floating_chat_header", "floating_group_statistics", "four_page_immersive"))
            check(SharedFloatingTargets.accepts(layout, owner), "existing layout owner " + owner);
        check(SharedFloatingTargets.accepts(insets, FOOTER) && SharedFloatingTargets.accepts(insets, "floating_chat_header"),
                "existing insets owners retained");
        check(!SharedFloatingTargets.accepts(layout, TOOLBAR) && !SharedFloatingTargets.accepts(insets, TOOLBAR),
                "toolbar constructor review grants no unrelated mutation target");
    }
    private static void constructorPairs(Executable[] targets) throws Throwable {
        Object receiver = new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(new android.content.Context());
        for (Executable target : targets) for (boolean firstToolbar : new boolean[]{false, true})
            for (boolean closeToolbar : new boolean[]{false, true}) {
                Native nativeHooks = new Native(); ResourceBudget used = budget(2); List<Throwable> errors = new ArrayList<>();
                SharedChatBindings shared = manager(nativeHooks, used, errors); List<String> seen = new ArrayList<>();
                AutoCloseable first = shared.subscribe(target, firstToolbar ? TOOLBAR : FOOTER, trace(firstToolbar ? TOOLBAR : FOOTER, seen));
                AutoCloseable second = shared.subscribe(target, firstToolbar ? FOOTER : TOOLBAR, trace(firstToolbar ? FOOTER : TOOLBAR, seen));
                AutoCloseable toolbar = firstToolbar ? first : second, footer = firstToolbar ? second : first;
                Object result = nativeHooks.invoke(target, receiver, arguments(target), seen, null);
                check(result == receiver && seen.equals(List.of(FOOTER + ":before", TOOLBAR + ":before", "host", TOOLBAR + ":after", FOOTER + ":after")),
                        "construction sequence is independent of enable order");
                check(nativeHooks.hooks.size() == 1 && used.used() == 2, "physical and subscription counts differ");
                seen.clear(); Throwable failure = new IllegalStateException("fixture host constructor error");
                try { nativeHooks.invoke(target, receiver, arguments(target), seen, failure); throw new AssertionError("host failure swallowed"); }
                catch (Throwable actual) { check(actual == failure, "exact host error propagated"); }
                check(seen.equals(List.of(FOOTER + ":before", TOOLBAR + ":before", "host")), "successful callbacks skipped on failure");
                (closeToolbar ? toolbar : footer).close();
                check(used.used() == 1 && nativeHooks.hooks.size() == 1, "closing either owner keeps the peer hook");
                seen.clear(); nativeHooks.invoke(target, receiver, arguments(target), seen, null);
                String peer = closeToolbar ? FOOTER : TOOLBAR;
                check(seen.equals(List.of(peer + ":before", "host", peer + ":after")), "peer survives independent disable");
                (closeToolbar ? footer : toolbar).close();
                check(used.used() == 0 && nativeHooks.hooks.isEmpty() && errors.isEmpty(), "both owner shares fully released");
            }
    }
    private static void allAttachedConsumers() throws Throwable {
        Method target = com.tencent.mm.pluginsdk.ui.chat.ChatFooter.class.getDeclaredMethod("onAttachedToWindow");
        for (boolean reverse : new boolean[]{false, true}) for (int round=0;round<20;round++) {
            Native hooks = new Native(); ResourceBudget used = budget(2); List<Throwable> errors = new ArrayList<>();
            SharedChatBindings shared = manager(hooks, used, errors); List<String> seen = new ArrayList<>();
            List<String> owners = new ArrayList<>(ATTACHED); if (reverse) java.util.Collections.reverse(owners);
            List<AutoCloseable> subscriptions = new ArrayList<>();
            for (String owner : owners) subscriptions.add(shared.subscribe(target, owner, trace(owner, seen)));
            List<String> ordered = new ArrayList<>(owners);
            ordered.sort(java.util.Comparator.comparingInt(owner -> SharedFloatingTargets.order(target, owner)));
            List<String> expected = new ArrayList<>(); for (String owner : ordered) expected.add(owner + ":before");
            expected.add("host"); for (int i = ordered.size() - 1; i >= 0; i--) expected.add(ordered.get(i) + ":after");
            hooks.invoke(target, new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(new android.content.Context()), new Object[0], seen, null);
            check(seen.equals(expected) && hooks.installed == 1 && used.used() == ATTACHED.size(), "all eight attached consumers coexist");
            for (AutoCloseable lease : subscriptions) lease.close();
            check(used.used() == 0 && hooks.hooks.isEmpty() && errors.isEmpty(), "all attached subscriptions clean independently");
        }
    }
    private static void failuresAndCycles(Executable[] targets) throws Throwable {
        for (int round = 0; round < 20; round++) {
            Native hooks = new Native(); ResourceBudget used = budget(2); List<Throwable> errors = new ArrayList<>();
            SharedChatBindings shared = manager(hooks, used, errors);
            hooks.failInstallAt = 2;
            AutoCloseable first = shared.subscribe(targets[0], TOOLBAR, FeatureInvocation::proceed);
            try { shared.subscribe(targets[1], TOOLBAR, FeatureInvocation::proceed); throw new AssertionError("partial install failure expected"); }
            catch (IllegalStateException expected) { check(used.used() == 1 && hooks.hooks.size() == 1, "second failure rolls back only unaccepted permit"); }
            first.close(); check(used.used() == 0 && hooks.hooks.isEmpty(), "caller rollback clears first accepted constructor");
            hooks.failInstallAt = 0;
            AutoCloseable a = shared.subscribe(targets[0], TOOLBAR, FeatureInvocation::proceed);
            AutoCloseable b = shared.subscribe(targets[1], TOOLBAR, FeatureInvocation::proceed);
            check(used.used() == 2, "exact two-constructor quota admitted");
            reject(() -> shared.subscribe(targets[0], TOOLBAR, FeatureInvocation::proceed), "third subscription exceeds owner quota");
            check(used.used() == 2, "capacity refusal does not retain extra permit");
            FeatureInterceptor late = hooks.hooks.get(targets[1]);
            a.close(); hooks.failClose = true;
            try { b.close(); throw new AssertionError("native cleanup failure expected"); }
            catch (IllegalStateException expected) { check(used.used() == 1 && hooks.hooks.size() == 1, "cleanup debt remains charged"); }
            reject(() -> shared.subscribe(targets[1], FOOTER, FeatureInvocation::proceed), "new owner cannot enter retiring target");
            List<String> seen = new ArrayList<>(); Object receiver = new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(new android.content.Context());
            hooks.invoke(targets[1], receiver, arguments(targets[1]), seen, null);
            check(seen.equals(List.of("host")) && late != null, "failed-unhook late callback is host passthrough");
            hooks.failClose = false; b.close(); b.close();
            check(used.used() == 0 && hooks.hooks.isEmpty() && errors.isEmpty(), "explicit retry and repeated close release once");
        }
    }
    private static void allPhysicalTargets(Executable[] constructors) throws Throwable {
        check(SharedFloatingTargets.CAPACITY == 5, "exact five-target physical declaration");
        var plan = new com.nice.mm.core.feature.FeatureResourcePlan(com.nice.mm.core.feature.FeatureDefinitions.all());
        check(plan.modifyingPartitions().get("floating_surface_sharing") == SharedFloatingTargets.CAPACITY
                        && plan.handlePartitions().get("floating_surface_sharing") == SharedFloatingTargets.CAPACITY,
                "real checked plan matches physical hook and handle capacity");
        List<Executable> targets = new ArrayList<>(List.of(constructors));
        targets.add(com.tencent.mm.pluginsdk.ui.chat.ChatFooter.class.getDeclaredMethod("onAttachedToWindow"));
        targets.add(com.tencent.mm.ui.KeyboardLinearLayout.class.getDeclaredMethod("onLayout", boolean.class,
                int.class, int.class, int.class, int.class));
        targets.add(com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout.class.getDeclaredMethod("fitSystemWindows", android.graphics.Rect.class));
        List<String> owners = List.of(TOOLBAR, TOOLBAR, FOOTER, "floating_chat_header", FOOTER);
        for (boolean reverse : new boolean[]{false, true}) {
            Native hooks = new Native(); ResourceBudget used = budget(8); List<Throwable> errors = new ArrayList<>();
            SharedChatBindings shared = manager(hooks, used, errors);
            List<AutoCloseable> leases = new ArrayList<>();
            for (int n = 0; n < targets.size(); n++) {
                int i = reverse ? targets.size() - n - 1 : n;
                leases.add(shared.subscribe(targets.get(i), owners.get(i), FeatureInvocation::proceed));
            }
            check(hooks.hooks.size() == 5 && used.used() == 5, "all existing layout targets and constructors fit simultaneously");
            for (AutoCloseable lease : leases) lease.close();
            check(hooks.hooks.isEmpty() && used.used() == 0 && errors.isEmpty(), "all physical targets release independently");
        }
        Native hooks = new Native(); ResourceBudget used = budget(8); List<Throwable> errors = new ArrayList<>();
        SharedChatBindings undersized = new SharedChatBindings(hooks, used, errors::add, SharedFloatingTargets::accepts,
                SharedFloatingTargets.CAPACITY - 1, SharedFloatingTargets::order);
        List<AutoCloseable> leases = new ArrayList<>();
        for (int i = 0; i < targets.size() - 1; i++)
            leases.add(undersized.subscribe(targets.get(i), owners.get(i), FeatureInvocation::proceed));
        reject(() -> undersized.subscribe(targets.get(4), owners.get(4), FeatureInvocation::proceed),
                "physical capacity rejection must not silently install a fifth target");
        check(hooks.hooks.size() == 4 && used.used() == 4, "physical refusal preserves accepted peers without excess permit");
        for (AutoCloseable lease : leases) lease.close();
        check(hooks.hooks.isEmpty() && used.used() == 0, "physical refusal cleanup releases accepted peers");
    }
    public static void main(String[] args) throws Throwable {
        Executable[] targets = constructors(); contracts(targets); constructorPairs(targets); allAttachedConsumers();
        allPhysicalTargets(targets); failuresAndCycles(targets);
        System.out.println("PASS toolbar production sharing: " + assertions + " assertions; exact constructors, dual owners, eight attached consumers, two enable/close orders, host identity/once/error, quota, partial rollback, late passthrough, retry and 20 cycles; no ART");
    }
}
