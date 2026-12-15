package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureInterceptor;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;

/** Exact chat-name and beforetransfer shared-adapter behavior; host methods are generated doubles. */
public final class ChatNameSharingChecks {
    static final String MEMBER = "member_title", TAIL = "real_name_tail", WIDTH = "group_nickname_width";
    static final String PROFILE = "profile_extension";
    static int checks;

    static void check(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }

    interface Work { void run() throws Exception; }

    static void rejected(Work work) throws Exception {
        try {
            work.run();
            throw new AssertionError("expected refusal");
        } catch (RejectedExecutionException | IllegalArgumentException expected) {
            // Exact-contract and capacity refusals must not change ownership.
        }
    }

    static void installFailure(Work work, String label) throws Exception {
        try {
            work.run();
            throw new AssertionError("expected native install failure");
        } catch (IllegalStateException expected) {
            check("fixture install".equals(expected.getMessage()), label);
        }
    }

    static final class Engine {
        final Map<Executable, FeatureInterceptor> hooks = new HashMap<>();
        final List<Throwable> errors = new ArrayList<>();
        boolean failInstall;
        boolean failClose;

        AutoCloseable install(Executable target, FeatureInterceptor callback) {
            if (failInstall) throw new IllegalStateException("fixture install");
            check(hooks.putIfAbsent(target, callback) == null, "one physical hook per exact target");
            return () -> {
                if (failClose) throw new IllegalStateException("fixture unhook");
                hooks.remove(target, callback);
            };
        }

        Object invoke(Executable target, List<String> events, Throwable hostFailure) throws Throwable {
            return invoke(hooks.get(target), target, events, hostFailure);
        }

        Object invoke(FeatureInterceptor callback, Executable target, List<String> events,
                      Throwable hostFailure) throws Throwable {
            check(callback != null, "physical hook remains callable");
            Object[] arguments = new Object[target.getParameterCount()];
            return callback.invoke(new FeatureInvocation() {
                public Object receiver() { return this; }
                public Object argument(int index) { return arguments[index]; }
                public int argumentCount() { return arguments.length; }
                public void argument(int index, Object value) { arguments[index] = value; }
                public Object result() { return null; }
                public Object proceed() throws Throwable {
                    events.add("host");
                    if (hostFailure != null) throw hostFailure;
                    return null;
                }
                public Object proceedWith(Object receiver, Object[] supplied) throws Throwable {
                    check(receiver == this && supplied.length == arguments.length,
                            "receiver/argument shape is preserved");
                    System.arraycopy(supplied, 0, arguments, 0, arguments.length);
                    return proceed();
                }
            });
        }
    }

    static FeatureInterceptor record(String owner, List<String> events) {
        return call -> {
            events.add(owner + ":before");
            Object result = call.proceed();
            events.add(owner + ":after");
            return result;
        };
    }

    static List<Method> chatTargets() throws Exception {
        return List.of(
                com.tencent.mm.ui.chatting.viewitems.b0.class.getDeclaredMethod(
                        "p", com.tencent.mm.ui.chatting.viewitems.h0.class, gk5.d.class,
                        com.tencent.mm.storage.e9.class, String.class),
                com.tencent.mm.ui.chatting.component.q2.class.getDeclaredMethod("w0"));
    }

    static Method beforeTransfer() throws Exception {
        return com.tencent.mm.plugin.remittance.model.i.class.getDeclaredMethod(
                "H", int.class, int.class, int.class, String.class,
                com.tencent.mm.network.y0.class, byte[].class);
    }

    static void contracts() throws Exception {
        Method binder = chatTargets().get(0);
        Method refresh = chatTargets().get(1);
        Method before = beforeTransfer();
        check(SharedChatNameBindings.accepts(binder, MEMBER), "instance b0.p member owner admitted");
        check(SharedChatNameBindings.accepts(binder, TAIL), "instance b0.p tail owner admitted");
        check(SharedChatNameBindings.accepts(refresh, MEMBER), "instance q2.w0 member owner admitted");
        check(SharedChatNameBindings.accepts(refresh, TAIL), "instance q2.w0 tail owner admitted");
        check(SharedChatNameBindings.accepts(binder, WIDTH), "instance b0.p width owner admitted");
        check(!SharedChatNameBindings.accepts(refresh, WIDTH), "width owner refused on unrelated nickname refresh");
        check(!SharedChatNameBindings.accepts(binder, PROFILE), "profile owner refused on chat-name target");
        check(SharedBeforeTransferQueries.accepts(before, PROFILE), "profile beforetransfer owner admitted");
        check(SharedBeforeTransferQueries.accepts(before, TAIL), "tail beforetransfer owner admitted");
        check(!SharedBeforeTransferQueries.accepts(before, MEMBER), "member owner refused on beforetransfer target");
        check(!SharedBeforeTransferQueries.accepts(
                com.tencent.mm.plugin.remittance.model.i.class.getDeclaredMethod(
                        "I", com.tencent.mm.network.y0.class), TAIL),
                "same declaring class wrong callback name refused");
        check(!SharedChatNameBindings.accepts(
                com.tencent.mm.ui.chatting.viewitems.b0.class.getDeclaredMethod(
                        "o", com.tencent.mm.ui.chatting.viewitems.h0.class, gk5.d.class,
                        String.class, com.tencent.mm.storage.e9.class), TAIL),
                "same declaring class wrong binder overload refused");
    }

    static void currentTitle() throws Throwable {
        var owner = com.tencent.mm.ui.chatting.viewitems.b0.class;
        var holder = com.tencent.mm.ui.chatting.viewitems.h0.class;
        Method binder = owner.getDeclaredMethod("p", holder, wk5.d.class, com.tencent.mm.storage.f9.class, String.class);
        Method mixed = owner.getDeclaredMethod("p", holder, wk5.d.class, com.tencent.mm.storage.e9.class, String.class);
        var component = com.tencent.mm.ui.chatting.component.v2.class;
        Method refresh = component.getDeclaredMethod("w0");
        for (var id : List.of(MEMBER, WIDTH, TAIL, PROFILE)) {
            check(!SharedChatNameBindings.accepts(mixed, id), "no cross-build nickname arguments");
            check(!SharedChatNameBindings.accepts(component.getDeclaredMethod("w0", boolean.class), id),
                    "no alternate refresh overload");
            check(SharedChatNameBindings.accepts(binder, id) == Set.of(MEMBER, WIDTH, TAIL).contains(id),
                    "3220 title, width and tail binder only");
            check(SharedChatNameBindings.accepts(refresh, id) == Set.of(MEMBER, TAIL).contains(id),
                    "3220 title and tail refresh only");
        }
        for (var order : List.of(List.of(MEMBER, WIDTH), List.of(WIDTH, MEMBER)))
            for (var closed : order) for (int cycle = 0; cycle < 20; cycle++) {
                var engine = new Engine();
                var budget = new ResourceBudget(Map.of(MEMBER, 2L, WIDTH, 1L, TAIL, 1L));
                var names = new SharedChatNameBindings(engine::install, budget, engine.errors::add);
                var events = new ArrayList<String>();
                var leases = new HashMap<String, AutoCloseable>();
                for (var id : order) leases.put(id, names.subscribe(binder, id, record(id, events)));
                var update = names.subscribe(refresh, MEMBER, record(MEMBER, events));
                var physical = engine.hooks.get(binder);
                rejected(() -> names.subscribe(chatTargets().get(1), TAIL, FeatureInvocation::proceed));
                check(budget.used() == 3 && engine.hooks.size() == 2, "exact capacity; no third physical slot");
                engine.invoke(binder, events, null);
                check(events.equals(List.of(WIDTH + ":before", MEMBER + ":before", "host", MEMBER + ":after", WIDTH + ":after")),
                        "width runs last in both orders");
                leases.get(closed).close();
                if (closed.equals(MEMBER)) update.close();
                var survivor = closed.equals(WIDTH) ? MEMBER : WIDTH;
                events.clear();
                engine.invoke(binder, events, null);
                check(events.equals(List.of(survivor + ":before", "host", survivor + ":after"))
                        && physical == engine.hooks.get(binder) && budget.used(closed) == 0,
                        "independent release preserves physical target");
                if (survivor.equals(MEMBER)) {
                    events.clear();
                    engine.invoke(refresh, events, null);
                    check(events.equals(List.of(MEMBER + ":before", "host", MEMBER + ":after")), "refresh survives width");
                    update.close();
                }
                leases.get(survivor).close();
                events.clear();
                engine.invoke(physical, binder, events, null);
                check(events.equals(List.of("host")) && engine.hooks.isEmpty() && budget.used() == 0 && engine.errors.isEmpty(),
                        "retired binder inert and all handles released");
            }
        widthSharing(binder, refresh);
        shared(binder, false);
        shared(refresh, false);
        failures(binder, false);
        failures(refresh, false);
    }

    static void shared(Executable target, boolean beforeTransfer) throws Throwable {
        String first = beforeTransfer ? PROFILE : MEMBER;
        String second = TAIL;
        for (boolean reverse : new boolean[] {false, true})
            for (boolean closeReverse : new boolean[] {false, true})
                for (int cycle = 0; cycle < 20; cycle++) {
                    Engine engine = new Engine();
                    ResourceBudget budget = new ResourceBudget(Map.of(first, 4L, second, 4L));
                    if (beforeTransfer) {
                        SharedBeforeTransferQueries shared =
                                new SharedBeforeTransferQueries(engine::install, budget, engine.errors::add);

                        List<String> events = new ArrayList<>();
                        String[] order = reverse ? new String[] {second, first} : new String[] {first, second};
                        Map<String, AutoCloseable> leases = new HashMap<>();
                        for (String owner : order)
                            leases.put(owner, shared.subscribe(target, owner, record(owner, events)));
                        check(engine.hooks.size() == 1 && budget.used() == 2,
                                "beforetransfer callers share one physical hook and each handle");
                        rejected(() -> shared.subscribe(target, first, FeatureInvocation::proceed));
                        engine.invoke(target, events, null);
                        check(events.equals(List.of(second + ":before", first + ":before", "host",
                                        first + ":after", second + ":after")),
                                "beforetransfer order is stable and host executes once");
                        String closed = closeReverse ? second : first;
                        String survivor = closeReverse ? first : second;
                        leases.get(closed).close();
                         check(engine.hooks.size() == 1 && budget.used() == 1
                                         && budget.used(closed) == 0 && budget.used(survivor) == 1,
                                 "closed owner releases only its permit");
                        events.clear();
                        engine.invoke(target, events, null);
                        check(events.equals(List.of(survivor + ":before", "host", survivor + ":after")),
                                "beforetransfer surviving owner and host each execute once");
                        leases.get(survivor).close();
                    } else {
                        SharedChatNameBindings shared =
                                new SharedChatNameBindings(engine::install, budget, engine.errors::add);
                        List<String> events = new ArrayList<>();
                        String[] order = reverse ? new String[] {second, first} : new String[] {first, second};
                        Map<String, AutoCloseable> leases = new HashMap<>();
                        for (String owner : order)
                            leases.put(owner, shared.subscribe(target, owner, record(owner, events)));
                        check(engine.hooks.size() == 1 && budget.used() == 2,
                                "chat-name callers share one physical hook and each handle");
                        rejected(() -> shared.subscribe(target, first, FeatureInvocation::proceed));
                        engine.invoke(target, events, null);
                        check(events.equals(List.of(second + ":before", first + ":before", "host",
                                        first + ":after", second + ":after")),
                                "chat-name order is stable and host executes once");
                        String closed = closeReverse ? second : first;
                        String survivor = closeReverse ? first : second;
                        leases.get(closed).close();
                         check(engine.hooks.size() == 1 && budget.used() == 1
                                         && budget.used(closed) == 0 && budget.used(survivor) == 1,
                                 "closed owner releases only its permit");
                        events.clear();
                        engine.invoke(target, events, null);
                        check(events.equals(List.of(survivor + ":before", "host", survivor + ":after")),
                                "chat-name surviving owner and host each execute once");
                        leases.get(survivor).close();
                    }
                    check(engine.hooks.isEmpty() && budget.used() == 0 && engine.errors.isEmpty(),
                            "normal close releases physical hook and caller permits");
                }
    }

    static void widthSharing(Method binder, Method refresh) throws Throwable {
        List<String> expected = List.of(WIDTH + ":before", TAIL + ":before", MEMBER + ":before", "host",
                MEMBER + ":after", TAIL + ":after", WIDTH + ":after");
        var orders = List.of(List.of(WIDTH, TAIL, MEMBER), List.of(WIDTH, MEMBER, TAIL),
                List.of(TAIL, WIDTH, MEMBER), List.of(TAIL, MEMBER, WIDTH),
                List.of(MEMBER, WIDTH, TAIL), List.of(MEMBER, TAIL, WIDTH));
        for (var order : orders) for (String closed : List.of(WIDTH, TAIL, MEMBER)) {
            Engine engine = new Engine();
            ResourceBudget budget = new ResourceBudget(Map.of(WIDTH, 2L, TAIL, 2L, MEMBER, 2L));
            SharedChatNameBindings shared = new SharedChatNameBindings(engine::install, budget, engine.errors::add);
            rejected(() -> shared.subscribe(refresh, WIDTH, FeatureInvocation::proceed));
            check(engine.hooks.isEmpty() && budget.used() == 0, "Refused refresh does not allocate width state");
            List<String> events = new ArrayList<>();
            Map<String, AutoCloseable> leases = new HashMap<>();
            for (String owner : order) leases.put(owner, shared.subscribe(binder, owner, record(owner, events)));
            check(engine.hooks.size() == 1 && budget.used() == 3,
                    "Three independent feature permits share one binder physical Hook");
            engine.invoke(binder, events, null);
            check(events.equals(expected), "Width always runs after native, title and tail binding");
            leases.get(closed).close();
            events.clear();
            engine.invoke(binder, events, null);
            check(engine.hooks.size() == 1 && budget.used() == 2 && budget.used(closed) == 0
                            && events.equals(expected.stream().filter(event -> !event.startsWith(closed + ":")).toList()),
                    "Closing any chat-name owner preserves the other two subscriptions and their order");
            for (var lease : leases.values()) lease.close();
            check(engine.hooks.isEmpty() && budget.used() == 0 && engine.errors.isEmpty(),
                    "All three chat-name feature permits and the physical Hook release cleanly");
        }
    }

    static void failures(Executable target, boolean beforeTransfer) throws Throwable {
        String first = beforeTransfer ? PROFILE : MEMBER;
        String second = TAIL;
        Engine engine = new Engine();
        ResourceBudget budget = new ResourceBudget(Map.of(first, 2L, second, 2L));
        final AutoCloseable[] firstLease = new AutoCloseable[1];
        IllegalStateException hostFailure = new IllegalStateException("host");
        if (beforeTransfer) {
            SharedBeforeTransferQueries shared =
                    new SharedBeforeTransferQueries(engine::install, budget, engine.errors::add);
            engine.failInstall = true;
            installFailure(() -> shared.subscribe(target, first, FeatureInvocation::proceed), "beforetransfer install failure");
            check(budget.used() == 0 && engine.hooks.isEmpty(), "beforetransfer install rollback");
            engine.failInstall = false;
            List<String> events = new ArrayList<>();
            firstLease[0] = shared.subscribe(target, first, call -> {
                try { return call.proceed(); } catch (Throwable ignored) { return null; }
            });
            try {
                engine.invoke(target, events, hostFailure);
                throw new AssertionError("host exception was swallowed");
            } catch (IllegalStateException expected) { check(expected == hostFailure && "host".equals(expected.getMessage()), "host identity preserved"); }
            firstLease[0].close();
            firstLease[0] = shared.subscribe(target, first, call -> null);
            events.clear();
            engine.invoke(target, events, null);
            check(events.isEmpty(), "intentional callback short-circuit skips host");
            firstLease[0].close();
            firstLease[0] = shared.subscribe(target, first, call -> { call.argument(0, "temporary"); throw new IllegalStateException("module"); });
            events.clear();
            engine.invoke(target, events, null);
            check(events.equals(List.of("host")) && engine.errors.size() == 1,
                    "before failure restores arguments and host runs once");
            firstLease[0].close();
        } else {
            SharedChatNameBindings shared =
                    new SharedChatNameBindings(engine::install, budget, engine.errors::add);
            engine.failInstall = true;
            installFailure(() -> shared.subscribe(target, first, FeatureInvocation::proceed), "chat-name install failure");
            check(budget.used() == 0 && engine.hooks.isEmpty(), "chat-name install rollback");
            engine.failInstall = false;
            List<String> events = new ArrayList<>();
            firstLease[0] = shared.subscribe(target, first, call -> {
                try { return call.proceed(); } catch (Throwable ignored) { return null; }
            });
            try {
                engine.invoke(target, events, hostFailure);
                throw new AssertionError("host exception was swallowed");
            } catch (IllegalStateException expected) { check(expected == hostFailure && "host".equals(expected.getMessage()), "host identity preserved"); }
            firstLease[0].close();
            firstLease[0] = shared.subscribe(target, first, call -> null);
            events.clear();
            engine.invoke(target, events, null);
            check(events.isEmpty(), "intentional callback short-circuit skips host");
            firstLease[0].close();
            firstLease[0] = shared.subscribe(target, first, call -> { call.argument(0, "temporary"); throw new IllegalStateException("module"); });
            events.clear();
            engine.invoke(target, events, null);
            check(events.equals(List.of("host")) && engine.errors.size() == 1,
                    "before failure restores arguments and host runs once");
            firstLease[0].close();
        }
        engine.failClose = false;
        check(budget.used() == 0 && engine.hooks.isEmpty(), "failure sequence clean");

        // Cleanup failure is charged and blocks a replacement until explicit retry.
        if (beforeTransfer) {
            SharedBeforeTransferQueries shared =
                    new SharedBeforeTransferQueries(engine::install, budget, engine.errors::add);
            AutoCloseable lease = shared.subscribe(target, first, FeatureInvocation::proceed);
            engine.failClose = true;
            try { lease.close(); throw new AssertionError("cleanup failure absent"); }
            catch (IllegalStateException expected) { }
            check(budget.used() == 1 && engine.hooks.size() == 1,
                    "beforetransfer failed unhook retains physical and caller charge");
            rejected(() -> shared.subscribe(target, first, FeatureInvocation::proceed));
            engine.failClose = false;
            lease.close(); lease.close();
        } else {
            SharedChatNameBindings shared =
                    new SharedChatNameBindings(engine::install, budget, engine.errors::add);
            AutoCloseable lease = shared.subscribe(target, first, FeatureInvocation::proceed);
            engine.failClose = true;
            try { lease.close(); throw new AssertionError("cleanup failure absent"); }
            catch (IllegalStateException expected) { }
            check(budget.used() == 1 && engine.hooks.size() == 1,
                    "chat-name failed unhook retains physical and caller charge");
            rejected(() -> shared.subscribe(target, first, FeatureInvocation::proceed));
            engine.failClose = false;
            lease.close(); lease.close();
        }
        check(budget.used() == 0 && engine.hooks.isEmpty(), "cleanup retry releases all charge");
    }

    public static void main(String[] args) throws Throwable {
        contracts();
        currentTitle();
        widthSharing(chatTargets().get(0), chatTargets().get(1));
        for (Method target : chatTargets()) { shared(target, false); failures(target, false); }
        shared(beforeTransfer(), true);
        failures(beforeTransfer(), true);
        System.out.println("PASS exact chat-name b0.p and q2/v2.w0 on both builds, 3220 title/width (80 cycles), beforetransfer i.H contracts, two-owner order/host-once, six three-owner binder enable orders and every independent close, width binder-only, install rollback, short-circuit, host/module exception isolation, failed-unhook retention/retry; checks=" + checks);
    }
}
