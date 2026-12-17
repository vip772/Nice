package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureInterceptor;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.core.xiaowei.QuoteXiaoweiCommand;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

/** Production SharedChatBindings, exact synthetic host names, no Android/ART implementation. */
public final class QuoteSendSharingChecks {
    private static int assertions;
    private static void check(boolean value, String reason) {
        assertions++;
        if (!value) throw new AssertionError(reason);
    }
    private static final class Call implements FeatureInvocation {
        Object[] arguments;
        int calls;
        boolean result = true;
        Throwable failure;
        Call(String text) { arguments = new Object[]{text, 7, new HashMap<>(Map.of("atuserlist", "manual"))}; }
        public Object receiver() { return this; }
        public Object argument(int i) { return arguments[i]; }
        public int argumentCount() { return arguments.length; }
        public void argument(int i, Object value) { arguments[i] = value; }
        public Object proceed() throws Throwable {
            calls++;
            if (failure != null) throw failure;
            return result;
        }
        public Object proceedWith(Object receiver, Object[] next) throws Throwable { arguments = next; return proceed(); }
    }
    public static void main(String[] args) throws Throwable {
        Class<?> footer = Class.forName("com.tencent.mm.pluginsdk.ui.chat.ChatFooter");
        for (String name : List.of("V0", "Q0")) {
            Method target = footer.getDeclaredMethod(name, String.class, Integer.class, HashMap.class);
            if (name.equals("V0")) {
                check(!SharedQuoteSendTargets.accepts(target, "quote_xiaowei")
                        && SharedQuoteSendTargets.accepts(target, "mention_extension"), "Older mention quote remains eligible; new feature refuses it");
                var old = new SharedChatBindings((method, callback) -> () -> { },
                        new ResourceBudget(Map.of("mention_extension", 1L)), failure -> { },
                        SharedQuoteSendTargets::accepts, 1, SharedQuoteSendTargets::order);
                old.subscribe(target, "mention_extension", FeatureInvocation::proceed).close();
                continue;
            }
            check(SharedQuoteSendTargets.accepts(target, "quote_xiaowei")
                    && SharedQuoteSendTargets.accepts(target, "mention_extension")
                    && !SharedQuoteSendTargets.accepts(target, "script_plugins"), "Only reviewed quote owners");
            for (boolean xiaoweiFirst : new boolean[]{true, false}) for (int cycle = 0; cycle < 20; cycle++) {
                ResourceBudget budget = new ResourceBudget(Map.of("quote_xiaowei", 1L, "mention_extension", 1L));
                FeatureInterceptor[] hook = {null};
                boolean[] failClose = {false};
                int[] installations = {0}, removed = {0};
                List<String> order = new ArrayList<>();
                var shared = new SharedChatBindings((method, action) -> {
                    installations[0]++;
                    hook[0] = action;
                    return () -> {
                        if (failClose[0]) throw new IllegalStateException("injected unhook failure");
                        removed[0]++;
                    };
                }, budget, ignored -> { }, SharedQuoteSendTargets::accepts, 1, SharedQuoteSendTargets::order);
                FeatureInterceptor edit = call -> {
                    order.add("xiaowei");
                    String prompt = QuoteXiaoweiCommand.prompt((String) call.argument(0), 2048);
                    if (prompt != null) call.argument(0, QuoteXiaoweiCommand.TOKEN + prompt);
                    return call.proceed();
                };
                FeatureInterceptor mention = call -> { order.add("mention:" + call.argument(0)); return call.proceed(); };
                AutoCloseable first = shared.subscribe(target, xiaoweiFirst ? "quote_xiaowei" : "mention_extension",
                        xiaoweiFirst ? edit : mention);
                AutoCloseable second = shared.subscribe(target, xiaoweiFirst ? "mention_extension" : "quote_xiaowei",
                        xiaoweiFirst ? mention : edit);
                var command = new Call("小薇 改色");
                Object originalSource = command.argument(2);
                check(Boolean.TRUE.equals(hook[0].invoke(command)) && command.calls == 1
                        && command.argument(0).equals("小薇改色") && command.argument(2) == originalSource,
                        "Actual outgoing body changes before one host call; manual source stays intact");
                check(order.equals(List.of("xiaowei", "mention:小薇改色")) && installations[0] == 1 && budget.used() == 2,
                        "Fixed order and one physical target in either installation order");
                order.clear();
                var ordinary = new Call("普通引用");
                ordinary.result = false;
                check(Boolean.FALSE.equals(hook[0].invoke(ordinary)) && ordinary.calls == 1
                        && ordinary.argument(0).equals("普通引用"), "Ordinary false result and payload pass through");
                var failing = new Call("普通引用");
                var nativeFailure = new IllegalArgumentException("native failure");
                failing.failure = nativeFailure;
                try { hook[0].invoke(failing); throw new AssertionError("Native failure swallowed"); }
                catch (IllegalArgumentException actual) { check(actual == nativeFailure && failing.calls == 1, "Native exception identity preserved"); }
                first.close();
                var survivor = new Call("ordinary");
                hook[0].invoke(survivor);
                check(survivor.calls == 1 && budget.used() == 1 && removed[0] == 0, "Closing one owner preserves the other");
                failClose[0] = true;
                try { second.close(); throw new AssertionError("Expected unhook failure"); }
                catch (IllegalStateException expected) { check(budget.used() == 1, "Failed last unhook retains budget"); }
                try { shared.subscribe(target, "quote_xiaowei", edit); throw new AssertionError("Expected retained target rejection"); }
                catch (RejectedExecutionException expected) { check(budget.used() == 1, "Failed target cannot be overwritten"); }
                failClose[0] = false;
                second.close();
                check(budget.used() == 0 && removed[0] == 1, "Explicit close retry releases exact last owner");
            }
        }
        System.out.println("PASS production quote sharing both profiles/orders: " + assertions + " assertions");
    }
}
