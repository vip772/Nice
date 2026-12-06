package com.nice.mm.runtime;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

/** Current real managers/registry; only native declarations and API102 Chain bodies are JVM doubles. */
public final class EntryLifecycleSharingChecks {
    private static final String HIDDEN = "me_entry_visibility", IMMERSIVE = "four_page_immersive";
    private static final Map<Executable, XposedInterface.Hooker> NATIVE = new HashMap<>();
    private static final Set<String> OBSERVERS = Set.of(IMMERSIVE, "pinned_groups", "swipe_quote", "input_hint");
    private static final List<String> FLOATING = List.of("floating_chat_header", "floating_chat_footer",
            "floating_group_statistics", IMMERSIVE, "swipe_quote", "input_hint");
    private static boolean failInstall, failUnhook;
    private static Method create, resume, mainResume, attached;
    private static int assertions;

    private static void check(boolean value, String detail) {
        assertions++;
        if (!value) throw new AssertionError(detail);
    }
    private static Object proxy(Class<?> type, InvocationHandler handler) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler);
    }
    private static XposedInterface api() {
        return (XposedInterface) proxy(XposedInterface.class, (self, operation, args) -> {
            if (!operation.getName().equals("hook")) throw new AssertionError(operation);
            Executable target = (Executable) args[0];
            return proxy(XposedInterface.HookBuilder.class, (builder, setting, values) -> {
                if (!setting.getName().equals("intercept")) return builder;
                if (failInstall) throw new IllegalStateException("injected entry installation failure");
                check(NATIVE.putIfAbsent(target, (XposedInterface.Hooker) values[0]) == null,
                        "exactly one physical hook per target");
                return proxy(XposedInterface.HookHandle.class, (handle, event, ignored) -> {
                    if (event.getName().equals("unhook")) {
                        if (failUnhook) throw new IllegalStateException("injected entry unhook failure");
                        NATIVE.remove(target);
                    }
                    return event.getName().equals("getExecutable") ? target : null;
                });
            });
        });
    }
    private static FeatureDefinition definition(String id) {
        return FeatureDefinitions.all().stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
    }
    private static Object field(RuntimeServices services, String name) throws Exception {
        Field field = RuntimeServices.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(services);
    }
    private static ResourceBudget budget(RuntimeServices services, String name) throws Exception {
        return (ResourceBudget) field(services, name);
    }
    private static RuntimeServices.ModificationTargets physical(RuntimeServices services) throws Exception {
        return (RuntimeServices.ModificationTargets) field(services, "modifying");
    }
    private static List<String> owners(Method method) {
        if (method.equals(attached)) return FLOATING;
        return method.equals(mainResume) ? List.of("pinned_groups", IMMERSIVE) : List.of(IMMERSIVE);
    }
    private static String adapter(Method target) {
        return target.equals(attached) ? "floating_surface_sharing" : "entry_lifecycle_sharing";
    }
    private static List<String> allOwners(Method method) {
        var all = new ArrayList<>(owners(method)); all.add(HIDDEN); return all;
    }
    private static void rejected(Throwing work, String detail) throws Exception {
        try { work.run(); throw new AssertionError(detail); }
        catch (RejectedExecutionException expected) { }
    }
    private interface Throwing { void run() throws Exception; }

    private static final class Case implements AutoCloseable {
        final List<Throwable> errors = new ArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final ConfigSchema schema = ConfigSchema.standard();
        final FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
        final Map<String, Object> values = new HashMap<>(schema.defaults());
        final List<String> trace = new ArrayList<>();
        final Set<String> active = new LinkedHashSet<>();
        final Method target;
        int visible = 9, installs;
        Case(Method target) {
            this.target = target;
            check(NATIVE.isEmpty(), "previous case released native hooks");
            for (String id : allOwners(target)) registry.register(definition(id), owner -> {
                installs++;
                if (OBSERVERS.contains(id)) owner.after(target, call -> {
                    check(call.result() == null, "successful observer retains void native result");
                    check(call.receiver() != null && call.argumentCount() == target.getParameterCount(),
                            "observer sees this invocation receiver/arguments");
                    try { call.argument(0, null); throw new AssertionError("observer wrote arguments"); }
                    catch (UnsupportedOperationException expected) { }
                    try { call.proceed(); throw new AssertionError("observer repeated native call"); }
                    catch (UnsupportedOperationException expected) { }
                    catch (Throwable failure) { throw new AssertionError(failure); }
                    try { call.proceedWith(new Object(), new Object[0]); throw new AssertionError("observer replaced receiver"); }
                    catch (UnsupportedOperationException expected) { }
                    catch (Throwable failure) { throw new AssertionError(failure); }
                    visible = 0; trace.add(id + ":after");
                });
                else {
                    FeatureInterceptor callback = call -> {
                        trace.add(id + ":before");
                        if (id.equals(HIDDEN)) visible = 0;
                        Object result = call.proceed();
                        visible = id.equals(HIDDEN) ? 8 : 0;
                        trace.add(id + ":after");
                        return result;
                    };
                    // The hidden runtime owns dynamically installed exclusive leases.
                    if (id.equals(HIDDEN)) owner.exclusiveModification(target, callback);
                    else owner.modify(target, callback);
                }
            });
        }
        void set(String id, boolean enabled) {
            values.put(definition(id).enabled().id(), enabled);
            registry.apply(values, 3180L);
            if (enabled && "ENABLED".equals(registry.states().get(id))) active.add(id); else active.remove(id);
        }
        void enabled(String id) {
            check("ENABLED".equals(registry.states().get(id)), "owner enabled: " + id + " " + registry.states() + " " + errors);
        }
        void invoke(XposedInterface.Hooker hook, Object receiver, AtomicInteger calls, RuntimeException failure) throws Throwable {
            List<Object> arguments = new ArrayList<>();
            for (Class<?> ignored : target.getParameterTypes()) arguments.add(null);
            var chain = (XposedInterface.Chain) proxy(XposedInterface.Chain.class, (self, method, values) -> {
                switch (method.getName()) {
                    case "getThisObject": return receiver;
                    case "getExecutable": return target;
                    case "getArgs": return arguments;
                    case "proceedWith":
                        check(values[0] == receiver, "native receiver identity retained");
                        arguments.clear(); arguments.addAll(Arrays.asList((Object[]) values[1]));
                        break;
                    case "proceed":
                        if (values != null && values.length == 1 && values[0] instanceof Object[] forwarded) {
                            arguments.clear(); arguments.addAll(Arrays.asList(forwarded));
                        }
                        break;
                    default: throw new AssertionError(method);
                }
                calls.incrementAndGet(); trace.add("host");
                check(arguments.size() == target.getParameterCount(), "native exact arguments retained");
                if (failure != null) throw failure;
                return null;
            });
            check(hook.intercept(chain) == null, "void native result retained");
        }
        void verifyInvocation() throws Throwable {
            trace.clear(); visible = 9;
            var calls = new AtomicInteger();
            invoke(NATIVE.get(target), new Object(), calls, null);
            check(calls.get() == 1, "host runs once");
            check(visible == (active.contains(HIDDEN) ? 8 : 0), "hidden is final writer; remaining native consumers survive");
            var sorted = new ArrayList<>(active);
            sorted.sort(Comparator.comparingInt(id -> id.equals(HIDDEN) ? -1 : SharedChatBindings.order(id)));
            var expected = new ArrayList<String>();
            for (String id : sorted) if (!OBSERVERS.contains(id)) expected.add(id + ":before");
            expected.add("host");
            Collections.reverse(sorted);
            for (String id : sorted) expected.add(id + ":after");
            check(trace.equals(expected), "existing relative order and final hidden after preserved: " + trace + " != " + expected);
            trace.clear();
            var sentinel = new IllegalStateException("native exception identity");
            try { invoke(NATIVE.get(target), new Object(), calls, sentinel); throw new AssertionError("host failure swallowed"); }
            catch (RuntimeException failure) { check(failure == sentinel, "same host exception escapes"); }
            check(calls.get() == 2 && trace.stream().noneMatch(e -> e.endsWith(":after")),
                    "failed native body runs once and produces no success observation or final hide");
        }
        void quotas() throws Exception {
            check(NATIVE.size() == 1 && physical(services).size() == 1, "one native physical reservation");
            check(budget(services, "handles").used(adapter(target)) == 1, "one charged adapter handle");
            check(budget(services, "handles").used("chat_binding_observers") == 0, "no competing generic observation");
            for (String id : active) {
                check(budget(services, "handles").used(id) == 1, "independent handles: " + id);
                check(budget(services, "afterSubscriptions").used(id) == (OBSERVERS.contains(id) ? 1 : 0),
                        "independent after quota: " + id);
            }
        }
        void empty() throws Exception {
            check(NATIVE.isEmpty(), "native hooks released");
            check(budget(services, "handles").used() == 0, "all physical/subscription/owned handle charges released");
            check(budget(services, "ownedHandles").used() == 0, "owned dynamic hook release");
            check(budget(services, "afterSubscriptions").used() == 0, "all successful observer charges released");
            check(physical(services).size() == 0 && physical(services).observationSize() == 0, "all physical reservations released");
        }
        @Override public void close() throws Exception {
            failInstall = false; failUnhook = false;
            registry.close(); registry.close(); services.close(); empty();
        }
    }

    private static void lifecycle() throws Throwable {
        int cycles = 0;
        for (Method method : List.of(create, resume, mainResume, attached)) {
            var existing = owners(method);
            List<List<String>> enableOrders = new ArrayList<>();
            var first = new ArrayList<String>(); first.add(HIDDEN); first.addAll(existing); enableOrders.add(first);
            var last = new ArrayList<>(existing); last.add(HIDDEN); enableOrders.add(last);
            for (List<String> order : enableOrders) for (boolean reverse : List.of(false, true)) try (Case c = new Case(method)) {
                for (int round = 0; round < 20; round++) {
                    for (String id : order) { c.set(id, true); c.enabled(id); }
                    c.quotas(); c.verifyInvocation();
                    var hook = NATIVE.get(method);
                    int installs = c.installs;
                    // Reapply is idempotent; explicit owner invalidation reinstalls only its subscription.
                    c.registry.apply(c.values, 3180L);
                    check(c.installs == installs, "unchanged configuration preserves installations");
                    c.registry.invalidate(HIDDEN); c.registry.apply(c.values, 3180L);
                    check(c.installs == installs + 1 && NATIVE.get(method) == hook, "hidden reinstall preserves all other owners and physical hook");
                    c.verifyInvocation();
                    var closing = new ArrayList<>(order); if (reverse) Collections.reverse(closing);
                    for (int i = 0; i < closing.size(); i++) {
                        c.set(closing.get(i), false);
                        for (int j = i + 1; j < closing.size(); j++) c.enabled(closing.get(j));
                        if (!c.active.isEmpty()) { c.quotas(); c.verifyInvocation(); }
                    }
                    c.empty();
                    c.trace.clear(); var calls = new AtomicInteger();
                    c.invoke(hook, new Object(), calls, null);
                    check(calls.get() == 1 && c.trace.equals(List.of("host")), "retired hook callback is inert");
                    check(c.errors.isEmpty(), "normal cycles have no hidden failures: " + c.errors);
                    cycles++;
                }
            }
        }
        System.out.println("PASS entry lifecycle + all six attached consumers: " + cycles
                + " cycles, both enable/close orders, owner reinstall, one native execution, exact exception identity, read-only observations, final hidden after, independent charged cleanup");
    }

    private static void failures() throws Throwable {
        for (Method method : List.of(create, resume, mainResume, attached)) {
            for (String id : allOwners(method)) try (Case c = new Case(method)) {
                failInstall = true; c.set(id, true);
                check("FAILED".equals(c.registry.states().get(id)), "installation failure reaches registry"); c.empty();
                failInstall = false; c.set(id, true); c.enabled(id); c.set(id, false); c.empty();
            }
            for (String last : allOwners(method)) try (Case c = new Case(method)) {
                c.set(last, true); c.enabled(last); var retired = NATIVE.get(method);
                failUnhook = true; c.set(last, false);
                check("FAILED".equals(c.registry.states().get(last)) && NATIVE.size() == 1, "failed last unhook remains owned");
                check(budget(c.services, "handles").used(last) == 1
                        && budget(c.services, "handles").used(adapter(method)) == 1, "failed cleanup remains charged");
                if (OBSERVERS.contains(last)) check(budget(c.services, "afterSubscriptions").used(last) == 1, "failed observation remains charged");
                String other = last.equals(HIDDEN) ? owners(method).get(0) : HIDDEN;
                c.set(other, true); check("FAILED".equals(c.registry.states().get(other)), "poisoned target rejects replacement owner");
                c.trace.clear(); var calls = new AtomicInteger(); c.invoke(retired, new Object(), calls, null);
                check(calls.get() == 1 && c.trace.equals(List.of("host")), "failed-close native callback is inert");
                failUnhook = false; c.set(other, false); c.set(last, false); c.empty();
                c.set(other, true); c.enabled(other); c.set(other, false); c.empty();
            }
            try (Case c = new Case(method)) {
                c.set(HIDDEN, true); c.enabled(HIDDEN);
                for (String observer : owners(method)) if (OBSERVERS.contains(observer)) {
                    if (method.equals(attached)) {
                        // The pre-existing floating contract admits these APIs; preserve that contract.
                        try (AutoCloseable ignored = c.services.modify(method, observer, call -> call.proceed())) {
                            check(NATIVE.size() == 1, "existing floating modifying API still shares physical hook");
                        }
                        try (AutoCloseable ignored = c.services.exclusiveModification(method, observer, call -> call.proceed())) {
                            check(NATIVE.size() == 1, "existing floating exclusive API still shares physical hook");
                        }
                    } else {
                        rejected(() -> c.services.modify(method, observer, call -> call.proceed()), "observer gained modifying path");
                        rejected(() -> c.services.exclusiveModification(method, observer, call -> call.proceed()), "observer gained exclusive path");
                    }
                }
                rejected(() -> c.services.after(method, "script_plugins", call -> {}), "unreviewed owner joined shared physical hook");
                rejected(() -> c.services.exclusiveModification(method, HIDDEN, call -> call.proceed()), "duplicate subscription admitted");
                c.quotas();
                String observer = owners(method).stream().filter(OBSERVERS::contains).findFirst().orElseThrow();
                try (AutoCloseable ignored = budget(c.services, "afterSubscriptions").reserve(observer, definition(observer).budget().afterTargets())) {
                    rejected(() -> c.services.after(method, observer, call -> {}), "observer bypassed quota");
                    check(budget(c.services, "handles").used(observer) == 0, "quota refusal leaks no generic handle");
                }
                c.verifyInvocation();
            }
            try (Case c = new Case(method)) {
                try (AutoCloseable ignored = budget(c.services, "handles").reserve(HIDDEN, definition(HIDDEN).budget().handles())) {
                    rejected(() -> c.services.exclusiveModification(method, HIDDEN, call -> call.proceed()), "subscription bypassed owner handle quota");
                    check(NATIVE.isEmpty() && physical(c.services).size() == 0, "quota failure installs no physical hook");
                }
                c.empty();
            }
        }
        System.out.println("PASS install rollback, every direct consumer last-unhook charged retry, poisoned-target refusal, retired callback suppression, duplicate/unknown/interface exclusions and after/handle quota refusal");
    }

    private static void toolbarConstructors() throws Throwable {
        Class<?> footer = com.tencent.mm.pluginsdk.ui.chat.ChatFooter.class;
        List<Constructor<?>> constructors = List.of(
                footer.getDeclaredConstructor(android.content.Context.class, android.util.AttributeSet.class),
                footer.getDeclaredConstructor(android.content.Context.class, android.util.AttributeSet.class, int.class));
        String toolbar = "chat_toolbar", floatingFooter = "floating_chat_footer";
        for (Constructor<?> target : constructors) for (boolean toolbarFirst : new boolean[]{false, true})
            for (boolean closeToolbar : new boolean[]{false, true}) {
                List<Throwable> errors = new ArrayList<>();
                try (RuntimeServices services = new RuntimeServices(api(), errors::add)) {
                    List<String> trace = new ArrayList<>();
                    FeatureInterceptor a = call -> { trace.add(floatingFooter + ":before"); Object result = call.proceed(); trace.add(floatingFooter + ":after"); return result; };
                    FeatureInterceptor b = call -> { trace.add(toolbar + ":before"); Object result = call.proceed(); trace.add(toolbar + ":after"); return result; };
                    AutoCloseable first = services.modify(target, toolbarFirst ? toolbar : floatingFooter, toolbarFirst ? b : a);
                    AutoCloseable second = services.exclusiveModification(target, toolbarFirst ? floatingFooter : toolbar, toolbarFirst ? a : b);
                    AutoCloseable toolbarLease = toolbarFirst ? first : second, footerLease = toolbarFirst ? second : first;
                    check(NATIVE.size() == 1 && physical(services).used("floating_surface_sharing") == 1,
                            "modify and exclusiveModification route exact constructor through one actual RuntimeServices adapter");
                    check(physical(services).used(toolbar) == 0 && physical(services).used(floatingFooter) == 0
                                    && budget(services, "handles").used(toolbar) == 1
                                    && budget(services, "handles").used(floatingFooter) == 1
                                    && budget(services, "handles").used("floating_surface_sharing") == 1,
                            "actual constructor physical and per-owner subscriptions charged separately");
                    XposedInterface.Hooker retired = NATIVE.get(target);
                    Object receiver = target.getParameterCount() == 2 ? constructors.get(0).newInstance(null, null)
                            : constructors.get(1).newInstance(null, null, 0);
                    AtomicInteger calls = new AtomicInteger();
                    invokeConstructor(target, retired, receiver, calls, trace, null);
                    check(calls.get() == 1 && trace.equals(List.of(floatingFooter + ":before", toolbar + ":before", "host", toolbar + ":after", floatingFooter + ":after")),
                            "actual constructor order independent of installation API and order");
                    trace.clear(); RuntimeException expected = new IllegalStateException("fixture native constructor failure");
                    try { invokeConstructor(target, retired, receiver, calls, trace, expected); throw new AssertionError("constructor failure swallowed"); }
                    catch (RuntimeException actual) { check(actual == expected, "actual constructor error identity retained"); }
                    check(calls.get() == 2 && trace.equals(List.of(floatingFooter + ":before", toolbar + ":before", "host")),
                            "failed constructor executes once without post-success callbacks");
                    (closeToolbar ? toolbarLease : footerLease).close(); trace.clear();
                    invokeConstructor(target, NATIVE.get(target), receiver, calls, trace, null);
                    String remaining = closeToolbar ? floatingFooter : toolbar;
                    check(NATIVE.size() == 1 && trace.equals(List.of(remaining + ":before", "host", remaining + ":after")),
                            "actual constructor peer survives independent owner close");
                    (closeToolbar ? footerLease : toolbarLease).close(); trace.clear();
                    invokeConstructor(target, retired, receiver, calls, trace, null);
                    check(trace.equals(List.of("host")) && NATIVE.isEmpty() && physical(services).size() == 0
                                    && budget(services, "handles").used() == 0 && errors.isEmpty(),
                            "actual constructor retired callback is inert and all subscriptions release");
                }
            }
        System.out.println("PASS actual RuntimeServices exact constructors through modify/exclusive APIs: both enable/close orders, host identity/once/error, peer survival and retired passthrough");
    }
    private static void invokeConstructor(Constructor<?> target, XposedInterface.Hooker hook, Object receiver,
                                          AtomicInteger calls, List<String> trace, RuntimeException failure) throws Throwable {
        List<Object> arguments = new ArrayList<>(Arrays.asList(target.getParameterCount() == 2
                ? new Object[]{null, null} : new Object[]{null, null, 0}));
        var chain = (XposedInterface.Chain) proxy(XposedInterface.Chain.class, (self, method, values) -> {
            switch (method.getName()) {
                case "getThisObject": return receiver;
                case "getExecutable": return target;
                case "getArgs": return arguments;
                case "proceedWith": check(values[0] == receiver, "constructor native receiver identity retained"); break;
                case "proceed": break;
                default: throw new AssertionError(method);
            }
            calls.incrementAndGet(); trace.add("host");
            if (failure != null) throw failure;
            return null;
        });
        check(hook.intercept(chain) == null, "constructor native result retained");
    }

    private static void toolbarAttachedRecovery() throws Throwable {
        String toolbar="chat_toolbar";
        var peers=new ArrayList<>(FLOATING);peers.add(HIDDEN);
        for(String peer:peers)for(boolean firstToolbar:new boolean[]{false,true})for(boolean closeToolbar:new boolean[]{false,true})
        for(int round=0;round<20;round++){
            var errors=new ArrayList<Throwable>();
            try(RuntimeServices services=new RuntimeServices(api(),errors::add)){
                var trace=new ArrayList<String>();
                var calls=new AtomicInteger();
                AutoCloseable a=null,b=null;
                try{
                    for(String owner:firstToolbar?List.of(toolbar,peer):List.of(peer,toolbar)){
                        AutoCloseable lease;
                        if(owner.equals(toolbar)||OBSERVERS.contains(owner))lease=services.after(attached,owner,call->{
                            trace.add(owner+":after");
                            check(call.argumentCount()==0&&call.result()==null,"attached success observer sees exact void contract");
                        });
                        else lease=services.modify(attached,owner,call->{trace.add(owner+":before");Object result=call.proceed();trace.add(owner+":after");return result;});
                        if(owner.equals(toolbar))a=lease;else b=lease;
                    }
                    check(NATIVE.size()==1&&physical(services).size()==1,"toolbar and every existing attached peer use one physical target");
                    var hook=NATIVE.get(attached);var receiver=new Object();
                    var chain=(XposedInterface.Chain)proxy(XposedInterface.Chain.class,(self,method,args)->switch(method.getName()){
                        case "getThisObject" -> receiver;case "getExecutable" -> attached;case "getArgs" -> List.of();
                        case "proceed","proceedWith" -> {calls.incrementAndGet();trace.add("host");yield null;}
                        default -> throw new AssertionError(method);
                    });
                    hook.intercept(chain);check(calls.get()==1&&trace.contains(toolbar+":after")&&trace.contains(peer+":after"),"both actual adapter subscribers execute after one native body");
                    (closeToolbar?a:b).close();trace.clear();hook.intercept(chain);
                    check(calls.get()==2&&trace.contains((closeToolbar?peer:toolbar)+":after")&&!trace.contains((closeToolbar?toolbar:peer)+":after"),"closing either actual subscriber preserves only peer responsibility");
                    (closeToolbar?b:a).close();
                    check(NATIVE.isEmpty()&&budget(services,"handles").used()==0&&budget(services,"afterSubscriptions").used()==0&&errors.isEmpty(),"actual shared attached resources return to zero");
                }finally{if(a!=null)a.close();if(b!=null)b.close();}
            }
        }
        System.out.println("PASS actual RuntimeServices toolbar attached sharing with all seven peers, 560 two-order/two-close cycles, one native call and zero residual shares");
    }
    public static void reserveA() { }
    public static void reserveB() { }
    public static void reserveC() { }
    public static void reserveD() { }
    public static void reserveE() { }

    private static void sharedCapacity() throws Exception {
        List<Throwable> errors = new ArrayList<>();
        try (RuntimeServices services = new RuntimeServices(api(), errors::add)) {
            var leases = new ArrayList<AutoCloseable>();
            try {
                for (Method target : List.of(create, resume, mainResume, attached)) {
                    leases.add(services.exclusiveModification(target, HIDDEN, call -> call.proceed()));
                    leases.add(services.after(target, IMMERSIVE, call -> {}));
                }
                leases.add(services.after(mainResume, "pinned_groups", call -> {}));
                Class<?> footer = com.tencent.mm.pluginsdk.ui.chat.ChatFooter.class;
                for (Constructor<?> constructor : List.of(
                        footer.getDeclaredConstructor(android.content.Context.class, android.util.AttributeSet.class),
                        footer.getDeclaredConstructor(android.content.Context.class, android.util.AttributeSet.class, int.class))) {
                    leases.add(services.modify(constructor, "chat_toolbar", FeatureInvocation::proceed));
                    leases.add(services.exclusiveModification(constructor, "floating_chat_footer", FeatureInvocation::proceed));
                }
                leases.add(services.modify(com.tencent.mm.ui.KeyboardLinearLayout.class.getDeclaredMethod("onLayout",
                        boolean.class, int.class, int.class, int.class, int.class), "floating_chat_header", FeatureInvocation::proceed));
                leases.add(services.modify(com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout.class.getDeclaredMethod("fitSystemWindows",
                        android.graphics.Rect.class), "floating_chat_footer", FeatureInvocation::proceed));
                check(NATIVE.size() == 8 && physical(services).size() == 8, "all three lifecycle and five floating targets coexist");
                check(physical(services).used("entry_lifecycle_sharing") == 3
                        && physical(services).used("floating_surface_sharing") == 5, "separate physical partitions charged exactly");
                check(budget(services, "handles").used("floating_surface_sharing") == 5
                                && budget(services, "handles").used("chat_toolbar") == 2
                                && budget(services, "handles").used("floating_chat_footer") == 3
                                && budget(services, "handles").used() == 23,
                        "five physical floating handles and fifteen independent caller subscriptions total 23 with entry adapter");
                check(budget(services, "handles").used(HIDDEN) == 4
                        && budget(services, "afterSubscriptions").used(IMMERSIVE) == 4, "per-feature subscriptions separate from physical targets");
                check(physical(services).used(HIDDEN) == 0 && physical(services).observationSize() == 0, "shared calls spend no exclusive feature slots or generic targets");
            } finally {
                Collections.reverse(leases); for (AutoCloseable lease : leases) lease.close();
            }
            check(NATIVE.isEmpty() && budget(services, "handles").used() == 0, "all concurrent target leases released");
            try (AutoCloseable a = physical(services).reserve(EntryLifecycleSharingChecks.class.getDeclaredMethod("reserveA"), "entry_lifecycle_sharing");
                 AutoCloseable b = physical(services).reserve(EntryLifecycleSharingChecks.class.getDeclaredMethod("reserveB"), "entry_lifecycle_sharing");
                 AutoCloseable c = physical(services).reserve(EntryLifecycleSharingChecks.class.getDeclaredMethod("reserveC"), "entry_lifecycle_sharing")) {
                rejected(() -> services.exclusiveModification(create, HIDDEN, call -> call.proceed()), "physical entry partition bypassed");
                check(NATIVE.isEmpty() && budget(services, "handles").used() == 0, "physical quota rejection rolls back subscriber permit");
            }
            try (AutoCloseable retried = services.exclusiveModification(create, HIDDEN, call -> call.proceed())) {
                check(NATIVE.size() == 1, "capacity refusal is retryable after physical slots return");
            }
            check(NATIVE.isEmpty() && physical(services).size() == 0 && budget(services, "handles").used() == 0, "capacity test leaves zero residue");
            Constructor<?> toolbarTarget = com.tencent.mm.pluginsdk.ui.chat.ChatFooter.class.getDeclaredConstructor(
                    android.content.Context.class, android.util.AttributeSet.class);
            var physicalReservations = new ArrayList<AutoCloseable>();
            try {
                for (String name : List.of("reserveA", "reserveB", "reserveC", "reserveD", "reserveE"))
                    physicalReservations.add(physical(services).reserve(EntryLifecycleSharingChecks.class.getDeclaredMethod(name),
                            "floating_surface_sharing"));
                rejected(() -> services.modify(toolbarTarget, "chat_toolbar", FeatureInvocation::proceed), "full physical floating partition bypassed");
                check(NATIVE.isEmpty() && budget(services, "handles").used() == 0,
                        "actual floating physical quota rejection rolls back caller permit before installation");
            } finally { for (AutoCloseable lease : physicalReservations) lease.close(); }
            try (AutoCloseable retried = services.modify(toolbarTarget, "chat_toolbar", FeatureInvocation::proceed)) {
                check(NATIVE.size() == 1 && physical(services).used("floating_surface_sharing") == 1,
                        "actual floating physical refusal retries after exact capacity returns");
            }
            check(NATIVE.isEmpty() && physical(services).size() == 0 && budget(services, "handles").used() == 0,
                    "floating capacity test leaves zero residue");
            check(errors.isEmpty(), "capacity failures do not hide callback errors");
        }
        System.out.println("PASS three entry plus five floating targets concurrent, physical/subscriber quotas separate, both physical partition refusal rollback and retry");
    }

    private static void contracts() throws Exception {
        for (Method method : List.of(create, resume, mainResume)) {
            check(SharedEntryLifecycleTargets.accepts(method, HIDDEN), "hidden exact modification admitted");
            check(SharedEntryLifecycleTargets.acceptsAfter(method, IMMERSIVE), "exact immersive success admitted");
            check(SharedEntryLifecycleTargets.acceptsAfter(method, "pinned_groups") == method.equals(mainResume), "pinned MainUI-only success");
            for (String id : List.of(IMMERSIVE, "pinned_groups", "floating_chat_header", "script_plugins"))
                check(!SharedEntryLifecycleTargets.accepts(method, id), "no foreign lifecycle mutation " + id);
            check(!SharedEntryLifecycleTargets.acceptsAfter(method, "script_plugins"), "unknown lifecycle observer rejected");
            check(!SharedFloatingTargets.accepts(method, HIDDEN), "lifecycle never enters floating domain");
        }
        check(SharedFloatingTargets.accepts(attached, HIDDEN), "hidden exact attached admitted");
        for (Method method : com.tencent.mm.ui.MoreTabUI.class.getDeclaredMethods())
            if (!method.equals(create) && !method.equals(resume)) check(!SharedEntryLifecycleTargets.acceptsAfter(method, IMMERSIVE), "wrong lifecycle method/signature rejected");
        for (Method method : List.of(
                com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout.class.getDeclaredMethod("fitSystemWindows", android.graphics.Rect.class),
                com.tencent.mm.ui.KeyboardLinearLayout.class.getDeclaredMethod("onLayout", boolean.class, int.class, int.class, int.class, int.class),
                com.tencent.mm.pluginsdk.ui.chat.ChatFooter.class.getDeclaredMethod("onDetachedFromWindow"))) {
            check(!SharedFloatingTargets.accepts(method, HIDDEN), "hidden cannot use unrelated floating targets");
            check(!SharedEntryLifecycleTargets.acceptsAfter(method, HIDDEN), "wrong lifecycle class rejected");
        }
        check(!SharedEntryLifecycleTargets.accepts(com.tencent.mm.ui.MoreTabUI.class.getDeclaredConstructor(), HIDDEN), "constructor rejected");
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        check(plan.modifyingPartitions().get("entry_lifecycle_sharing") == 3 && plan.handlePartitions().get("entry_lifecycle_sharing") == 3L,
                "three entry physical and physical handle slots");
        check(plan.modifyingPartitions().get("floating_surface_sharing") == 5
                        && plan.handlePartitions().get("floating_surface_sharing") == 5L
                        && SharedFloatingTargets.CAPACITY == 5 && plan.modifyingPartitions().get("home_surface_sharing") == 5,
                "five audited floating physical/handle slots and existing home partition");
        var key = new com.nice.mm.core.config.SettingKey<>("entry_lifecycle_sharing.enabled", "entry_lifecycle_sharing",
                Boolean.class, false, 1, com.nice.mm.core.config.BackupPolicy.INCLUDE, value -> true);
        FeatureDefinition sample = definition(HIDDEN);
        var reserved = new FeatureDefinition("entry_lifecycle_sharing", sample.title(), sample.keywords(), sample.route(),
                key, List.of(key), sample.processes(), sample.versions(), 1, sample.budget());
        try { new FeatureResourcePlan(List.of(reserved)); throw new AssertionError("adapter owner available to feature"); }
        catch (IllegalArgumentException expected) { }
        check(plan.total(FeatureBudget::cacheBytes) <= FeatureResourcePlan.MAX_CACHE_BYTES, "existing global cache envelope remains fixed");
    }
    public static void main(String[] args) throws Exception {
        create = com.tencent.mm.ui.MoreTabUI.class.getDeclaredMethod("onActivityCreated", android.os.Bundle.class);
        resume = com.tencent.mm.ui.MoreTabUI.class.getDeclaredMethod("onResume");
        mainResume = com.tencent.mm.ui.conversation.MainUI.class.getDeclaredMethod("onResume");
        attached = com.tencent.mm.pluginsdk.ui.chat.ChatFooter.class.getDeclaredMethod("onAttachedToWindow");
        try { contracts(); lifecycle(); failures(); toolbarConstructors(); toolbarAttachedRecovery();sharedCapacity(); }
        catch (Exception | Error failure) { throw failure; }
        catch (Throwable failure) { throw new AssertionError(failure); }
        System.out.println("PASS " + assertions + " manager assertions; current RuntimeServices/FeatureRegistry and audited exact predicates.");
        System.out.println("Boundary: explicit JVM native/API102 bodies, not business renderer behavior, ART, pixels, R8 or device performance acceptance.");
    }
}
