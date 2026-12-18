package com.nice.mm.runtime;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Real managers/registry and API102 dispatch; native Chain and renderer bodies are JVM doubles. */
public final class HomeVisibilitySharingChecks {
    private static final HostProfile PROFILE = HostProfile.valueOf(
            System.getProperty("nice.profile", HostProfile.V8078_3180.name()));
    private static final FeatureEnvironment ENVIRONMENT = HostCapabilityManifest.environment(PROFILE);
    private static final String MONET = MonetSettings.ID;
    private static final String SIDE = HomeSidePanelSettings.ID;
    private static final String IMMERSIVE = ImmersiveSettings.ID;
    private static final Map<Executable, XposedInterface.Hooker> NATIVE = new HashMap<>();
    private static Method target;
    private static boolean failInstall, failUnhook;

    private static void check(boolean value, String detail) {
        if (!value) throw new AssertionError(detail);
    }

    private static Object proxy(Class<?> type, InvocationHandler handler) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler);
    }

    private static XposedInterface api() {
        return (XposedInterface) proxy(XposedInterface.class, (self, operation, args) -> {
            if (!operation.getName().equals("hook")) throw new AssertionError(operation);
            Executable method = (Executable) args[0];
            return proxy(XposedInterface.HookBuilder.class, (builder, setting, values) -> {
                if (!setting.getName().equals("intercept")) return builder;
                if (failInstall) throw new IllegalStateException("injected install failure");
                check(NATIVE.putIfAbsent(method, (XposedInterface.Hooker) values[0]) == null,
                        "a target must have exactly one physical Hook");
                return proxy(XposedInterface.HookHandle.class, (handle, event, ignored) -> {
                    if (event.getName().equals("unhook")) {
                        if (failUnhook) throw new IllegalStateException("injected unhook failure");
                        NATIVE.remove(method);
                    }
                    return event.getName().equals("getExecutable") ? method : null;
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

    private static void invoke(XposedInterface.Hooker hook, AtomicInteger calls,
                               AtomicInteger argument, RuntimeException failure) throws Throwable {
        invoke(hook, calls, argument, failure, new android.view.View(new android.content.Context()));
    }
    private static void invoke(XposedInterface.Hooker hook, AtomicInteger calls, AtomicInteger argument,
                               RuntimeException failure, android.view.View receiver) throws Throwable {
        List<Object> args = new ArrayList<>(List.of(0));
        var chain = (XposedInterface.Chain) proxy(XposedInterface.Chain.class, (self, method, values) -> {
            switch (method.getName()) {
                case "getThisObject": return receiver;
                case "getExecutable": return target;
                case "getArgs": return args;
                case "proceedWith":
                    check(values[0] == receiver, "receiver identity retained");
                    args.clear(); args.addAll(Arrays.asList((Object[]) values[1]));
                    // Fall through to the same native body, never a second execution.
                case "proceed":
                    if (values != null && values.length == 1 && values[0] instanceof Object[] forwarded) {
                        args.clear(); args.addAll(Arrays.asList(forwarded));
                    }
                    calls.incrementAndGet();
                    argument.set((Integer) args.get(0));
                    if (failure != null) throw failure;
                    receiver.setVisibility(argument.get());
                    return null;
                default: throw new AssertionError(method);
            }
        });
        check(hook.intercept(chain) == null, "native void result retained");
    }

    private static final class Case implements AutoCloseable {
        final List<Throwable> errors = new ArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final ConfigSchema schema = ConfigSchema.standard();
        final FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
        final Map<String, Object> values = new HashMap<>(schema.defaults());
        final List<String> trace = new ArrayList<>();
        int observed;

        Case() {
            check(NATIVE.isEmpty(), "previous case released native state");
            registry.register(definition(MONET), owner -> owner.after(target, call -> {
                check(call.result() == null, "observer sees successful native void result");
                try { call.argument(0, 0); throw new AssertionError("observer can write"); }
                catch (UnsupportedOperationException expected) { }
                try { call.proceed(); throw new AssertionError("observer can repeat native call"); }
                catch (UnsupportedOperationException expected) { }
                catch (Throwable failure) { throw new AssertionError(failure); }
                trace.add("monet:" + call.argument(0)); observed++;
            }));
            registry.register(definition(SIDE), owner -> owner.modify(target, call -> {
                trace.add("side");
                if ((Integer) call.argument(0) == 0) call.argument(0, 4);
                return call.proceed();
            }));
            registry.register(definition(IMMERSIVE), owner -> owner.exclusiveModification(target, call -> {
                trace.add("immersive");
                if ((Integer) call.argument(0) == 4) call.argument(0, 8);
                return call.proceed();
            }));
        }

        void set(String id, boolean enabled) {
            values.put(definition(id).enabled().id(), enabled);
            registry.apply(values, ENVIRONMENT);
        }

        void enabled(String id) {
            check("ENABLED".equals(registry.states().get(id)),
                    "visibility owner must install: " + id + " " + registry.states() + " " + errors);
        }

        void empty() throws Exception {
            check(NATIVE.isEmpty(), "native Hook released");
            check(budget(services, "handles").used() == 0, "generic and physical handles released");
            check(budget(services, "afterSubscriptions").used() == 0, "success subscriptions released");
            var physical = (RuntimeServices.ModificationTargets) field(services, "modifying");
            check(physical.size() == 0 && physical.observationSize() == 0, "all target reservations released");
        }

        @Override public void close() throws Exception {
            failInstall = false; failUnhook = false;
            registry.close(); registry.close(); services.close(); empty();
        }
    }

    private static void permutations() throws Throwable {
        List<List<String>> orders = List.of(List.of(MONET, SIDE, IMMERSIVE), List.of(MONET, IMMERSIVE, SIDE),
                List.of(SIDE, MONET, IMMERSIVE), List.of(SIDE, IMMERSIVE, MONET),
                List.of(IMMERSIVE, MONET, SIDE), List.of(IMMERSIVE, SIDE, MONET));
        for (List<String> order : orders) for (boolean reverseClose : List.of(false, true)) {
            try (Case c = new Case()) {
                for (int cycle = 0; cycle < 20; cycle++) {
                    for (String id : order) { c.set(id, true); c.enabled(id); }
                    check(NATIVE.size() == 1, "three owners share one physical target");
                    check(budget(c.services, "handles").used("home_surface_sharing") == 1,
                            "one charged shared physical handle");
                    for (String id : List.of(MONET, SIDE, IMMERSIVE))
                        check(budget(c.services, "handles").used(id) == 1, "each owner pays one handle");
                    check(budget(c.services, "afterSubscriptions").used(MONET) == 1,
                            "Monet retains its existing success-observation quota");
                    check(budget(c.services, "handles").used("chat_binding_observers") == 0,
                            "visibility does not install a competing generic observer");
                    c.trace.clear();
                    var calls = new AtomicInteger(); var argument = new AtomicInteger();
                    int before = c.observed;
                    invoke(NATIVE.get(target), calls, argument, null);
                    check(calls.get() == 1 && argument.get() == 8 && c.observed == before + 1,
                            "host once, visibility modifiers preserved and Monet notified");
                    check(c.trace.equals(List.of("side", "immersive", "monet:8")),
                            "fixed side/immersive/Monet order independent of installation " + c.trace);
                    RuntimeException failure = new IllegalStateException("native failure sentinel");
                    try { invoke(NATIVE.get(target), calls, argument, failure); throw new AssertionError("host error swallowed"); }
                    catch (RuntimeException caught) { check(caught == failure, "host exception identity retained"); }
                    check(calls.get() == 2 && c.observed == before + 1, "failed host is not a success event");
                    List<String> close = new ArrayList<>(order);
                    if (reverseClose) Collections.reverse(close);
                    for (int i = 0; i < close.size(); i++) {
                        c.set(close.get(i), false);
                        for (int j = i + 1; j < close.size(); j++) c.enabled(close.get(j));
                        if (i < close.size() - 1) {
                            check(NATIVE.size() == 1, "closing one owner preserves others");
                            invoke(NATIVE.get(target), calls, argument, null);
                        }
                    }
                    c.empty();
                    check(c.errors.isEmpty(), "normal lifecycle has no hidden failures " + c.errors);
                }
            }
        }
        System.out.println("PASS View.setVisibility: six enable orders, both close orders x20 (240 cycles), one native target, independent quotas, modifier order, read-only success observation, original host failure and zero residue");
    }

    private static void redundantVisible() throws Throwable {
        try (Case c = new Case()) {
            c.set(MONET, true);
            c.enabled(MONET);
            var calls = new AtomicInteger();
            var argument = new AtomicInteger();
            invoke(NATIVE.get(target), calls, argument, null);
            check(calls.get() == 1 && argument.get() == 0 && c.observed == 0,
                    "Repeated VISIBLE still calls the host exactly once without a Monet reveal");
            var failure = new IllegalStateException("redundant native failure");
            try { invoke(NATIVE.get(target), calls, argument, failure); throw new AssertionError("host error swallowed"); }
            catch (RuntimeException caught) { check(caught == failure, "redundant call propagates original failure"); }
            check(calls.get() == 2 && c.observed == 0, "failed repeated VISIBLE stays silent");
            var hidden = new android.view.View(new android.content.Context());
            hidden.setVisibility(android.view.View.GONE);
            invoke(NATIVE.get(target), calls, argument, null, hidden);
            check(calls.get() == 3 && c.observed == 1 && hidden.getVisibility() == android.view.View.VISIBLE,
                    "GONE to VISIBLE reaches the successful observer");
            invoke(NATIVE.get(target), calls, argument, null, hidden);
            check(calls.get() == 4 && c.observed == 1 && c.errors.isEmpty(), "Only the genuine reveal is observed");
        }
        System.out.println("PASS " + PROFILE + " visibility transitions, repeated VISIBLE, native execution and failure identity");
    }
    private static void failuresAndExclusion() throws Throwable {
        for (String id : List.of(MONET, SIDE, IMMERSIVE)) try (Case c = new Case()) {
            failInstall = true; c.set(id, true);
            check("FAILED".equals(c.registry.states().get(id)), "native installation failure reported");
            c.empty();
            failInstall = false; c.set(id, true); c.enabled(id); c.set(id, false); c.empty();
        }
        for (String last : List.of(MONET, SIDE, IMMERSIVE)) try (Case c = new Case()) {
            c.set(last, true); c.enabled(last);
            var retired = NATIVE.get(target);
            failUnhook = true; c.set(last, false);
            check("FAILED".equals(c.registry.states().get(last)) && NATIVE.size() == 1,
                    "failed last unhook retains physical target");
            check(budget(c.services, "handles").used(last) == 1
                    && budget(c.services, "handles").used("home_surface_sharing") == 1,
                    "failed cleanup retains owner and physical quotas");
            if (last.equals(MONET)) check(budget(c.services, "afterSubscriptions").used(MONET) == 1,
                    "failed Monet cleanup retains success-observation quota");
            String other = last.equals(MONET) ? SIDE : MONET;
            c.set(other, true);
            check("FAILED".equals(c.registry.states().get(other)), "poisoned target cannot be overwritten");
            var calls = new AtomicInteger(); var argument = new AtomicInteger();
            c.trace.clear(); int before = c.observed;
            invoke(retired, calls, argument, null);
            check(calls.get() == 1 && c.trace.isEmpty() && c.observed == before,
                    "failed-close and late native callbacks are inert");
            failUnhook = false; c.set(other, false); c.set(last, false); c.empty();
            c.set(other, true); c.enabled(other); c.set(other, false); c.empty();
        }
        try (Case c = new Case()) {
            c.set(SIDE, true); c.enabled(SIDE);
            try { c.services.modify(target, MONET, call -> call.proceed()); throw new AssertionError("Monet modifier admitted"); }
            catch (java.util.concurrent.RejectedExecutionException expected) { }
            try { c.services.exclusiveModification(target, MONET, call -> call.proceed()); throw new AssertionError("Monet exclusive modifier admitted"); }
            catch (java.util.concurrent.RejectedExecutionException expected) { }
            try { c.services.after(target, "script_plugins", call -> {}); throw new AssertionError("unknown observer admitted"); }
            catch (java.util.concurrent.RejectedExecutionException expected) { }
            check(NATIVE.size() == 1 && budget(c.services, "handles").used(MONET) == 0,
                    "unreviewed interfaces/owners remain excluded without permit leak");
            AutoCloseable quota = budget(c.services, "afterSubscriptions").reserve(MONET, definition(MONET).budget().afterTargets());
            try {
                try { c.services.after(target, MONET, call -> {}); throw new AssertionError("phase quota bypassed"); }
                catch (java.util.concurrent.RejectedExecutionException expected) { }
                check(NATIVE.size() == 1 && budget(c.services, "handles").used(MONET) == 0,
                        "quota refusal leaves existing side modifier intact");
            } finally { quota.close(); }
        }
        System.out.println("PASS visibility native install rollback, all three last-unhook failures/charged retry, inert retired callbacks, unknown/modify interface exclusion and phase quota refusal");
    }

    public static void main(String[] args) throws Exception {
        target = android.view.View.class.getDeclaredMethod("setVisibility", int.class);
        check(target.getReturnType() == void.class && !Modifier.isStatic(target.getModifiers()),
                "exact AOSP instance View.setVisibility(int):void contract");
        try { permutations(); redundantVisible(); failuresAndExclusion(); }
        catch (Exception | Error failure) { throw failure; }
        catch (Throwable failure) { throw new AssertionError(failure); }
        System.out.println("Boundary: real RuntimeServices/FeatureRegistry, explicit JVM native bodies; not full renderers, ART/pixels or device performance acceptance.");
    }
}
