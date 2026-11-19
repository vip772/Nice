package com.nice.mm.runtime;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureDefinition;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.feature.ImmersiveSettings;
import com.nice.mm.core.feature.MonetSettings;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.core.lifecycle.SharedHooks;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Actual RuntimeServices/FeatureRegistry/FeatureContext observer sharing, not either renderer.
 * setTo(I)V is retained in host-3180-declarations.json (LauncherUIBottomTabView, flags=1),
 * and BackgroundBeautyRuntime source-06 observes that exact method successfully.
 * The Android/host declaration graph and API102 Chain are explicit JVM doubles; no ART call.
 */
public final class MonetTabSharingChecks {
    private static final String MONET = MonetSettings.ID;
    private static final String IMMERSIVE = ImmersiveSettings.ID;
    private static final Map<Executable, XposedInterface.Hooker> NATIVE = new LinkedHashMap<>();
    private static Method selected;
    private static boolean failInstall, failUnhook;
    private static int physicalInstalls;

    private MonetTabSharingChecks() { }

    private static void check(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }

    private static Object proxy(Class<?> type, java.lang.reflect.InvocationHandler handler) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler);
    }

    private static XposedInterface api() {
        return (XposedInterface) proxy(XposedInterface.class, (self, operation, arguments) -> {
            if (!operation.getName().equals("hook")) throw new UnsupportedOperationException(operation.getName());
            Executable method = (Executable) arguments[0];
            return proxy(XposedInterface.HookBuilder.class, (builder, setting, values) -> {
                if (!setting.getName().equals("intercept")) return builder;
                if (failInstall) throw new IllegalStateException("injected native installation failure");
                check(NATIVE.putIfAbsent(method, (XposedInterface.Hooker) values[0]) == null,
                        "one physical target may not be installed twice");
                physicalInstalls++;
                return proxy(XposedInterface.HookHandle.class, (handle, event, ignored) -> {
                    if (event.getName().equals("unhook")) {
                        if (failUnhook) throw new IllegalStateException("injected native cleanup failure");
                        NATIVE.remove(method);
                    }
                    return event.getName().equals("getExecutable") ? method : null;
                });
            });
        });
    }

    private static void invoke(XposedInterface.Hooker interceptor, int index,
                               AtomicInteger nativeCalls, RuntimeException hostFailure) throws Throwable {
        var chain = (XposedInterface.Chain) proxy(XposedInterface.Chain.class, (self, operation, values) ->
                switch (operation.getName()) {
                    case "getThisObject" -> null; // declaration-only instance; neither observer needs its receiver
                    case "getExecutable" -> selected;
                    case "getArgs" -> List.of(index);
                    case "proceed", "proceedWith" -> {
                        nativeCalls.incrementAndGet();
                        if (hostFailure != null) throw hostFailure;
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException(operation.getName());
                });
        interceptor.intercept(chain);
    }

    private static void invoke(int index, AtomicInteger nativeCalls) throws Throwable {
        var interceptor = NATIVE.get(selected);
        check(interceptor != null, "selected target installed");
        invoke(interceptor, index, nativeCalls, null);
    }

    private static Object field(RuntimeServices services, String name) throws Exception {
        Field field = RuntimeServices.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(services);
    }

    private static ResourceBudget budget(RuntimeServices services, String name) throws Exception {
        return (ResourceBudget) field(services, name);
    }

    private static SharedHooks<?, ?> observers(RuntimeServices services) throws Exception {
        return (SharedHooks<?, ?>) field(services, "hooks");
    }

    private static FeatureDefinition definition(String id) {
        return FeatureDefinitions.all().stream().filter(item -> item.id().equals(id)).findFirst().orElseThrow();
    }

    private static final class Case implements AutoCloseable {
        final List<Throwable> failures = new ArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), failures::add);
        final ConfigSchema schema = ConfigSchema.standard();
        final FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", failures::add);
        final Map<String, Object> values = new HashMap<>(schema.defaults());
        final Map<String, AtomicInteger> notifications = Map.of(MONET, new AtomicInteger(), IMMERSIVE, new AtomicInteger());

        Case(boolean monetFirst) {
            check(NATIVE.isEmpty(), "no native state left from prior case");
            for (String id : monetFirst ? List.of(MONET, IMMERSIVE) : List.of(IMMERSIVE, MONET)) {
                registry.register(definition(id), owner -> owner.after(selected, call -> {
                    check(call.argumentCount() == 1 && call.argument(0) instanceof Integer, "native setTo argument retained");
                    check(call.result() == null, "void native result retained");
                    try { call.argument(0, 9); throw new AssertionError("observer changed argument"); }
                    catch (UnsupportedOperationException expected) { }
                    try { call.proceed(); throw new AssertionError("observer repeated host"); }
                    catch (UnsupportedOperationException expected) { }
                    catch (Throwable failure) { throw new AssertionError(failure); }
                    notifications.get(id).incrementAndGet();
                }));
            }
        }

        void set(String id, boolean enabled) {
            values.put(id.equals(MONET) ? MonetSettings.ENABLED.id() : ImmersiveSettings.ENABLE.id(), enabled);
            registry.apply(values, 3180L);
        }

        int count(String id) { return notifications.get(id).get(); }

        void enabled(String id) { check("ENABLED".equals(registry.states().get(id)), id + " is installed"); }

        void empty() throws Exception {
            check(NATIVE.isEmpty(), "no physical hook residue");
            check(budget(services, "handles").used() == 0, "all generic/physical permits released");
            check(budget(services, "afterSubscriptions").used() == 0, "all phase permits released");
            check(observers(services).pointCount() == 0 && observers(services).subscriptionCount() == 0,
                    "all shared points and subscriptions released");
            check(((RuntimeServices.ModificationTargets) field(services, "modifying")).observationSize() == 0,
                    "physical target exclusion reservation released");
        }

        @Override public void close() throws Exception {
            failInstall = false;
            failUnhook = false;
            registry.close();
            registry.close();
            services.close();
            empty();
        }
    }

    private static void bothOrders() throws Throwable {
        for (boolean monetFirst : List.of(false, true)) {
            for (boolean closeMonetFirst : List.of(false, true)) {
                try (Case c = new Case(monetFirst)) {
                    String first = monetFirst ? MONET : IMMERSIVE, second = monetFirst ? IMMERSIVE : MONET;
                    String closeFirst = closeMonetFirst ? MONET : IMMERSIVE;
                    String surviving = closeMonetFirst ? IMMERSIVE : MONET;
                    for (int cycle = 0; cycle < 20; cycle++) {
                        int installs = physicalInstalls;
                        int monetCount = c.count(MONET), immersiveCount = c.count(IMMERSIVE);
                        c.set(first, true); c.enabled(first);
                        c.set(second, true); c.enabled(second);
                        check(NATIVE.size() == 1 && physicalInstalls == installs + 1, "one physical observer hook for two owners");
                        check(observers(c.services).pointCount() == 1 && observers(c.services).subscriptionCount() == 2,
                                "two independently charged subscriptions");
                        check(budget(c.services, "handles").used(MONET) == 1
                                && budget(c.services, "handles").used(IMMERSIVE) == 1, "caller permits isolated");
                        check(budget(c.services, "handles").used("chat_binding_observers") == 1,
                                "one shared native physical handle");
                        var nativeCalls = new AtomicInteger();
                        invoke(2, nativeCalls);
                        check(nativeCalls.get() == 1 && c.count(MONET) == monetCount + 1
                                && c.count(IMMERSIVE) == immersiveCount + 1, "host once then both success observers");
                        RuntimeException original = new IllegalStateException("native failure sentinel");
                        try { invoke(NATIVE.get(selected), 1, nativeCalls, original); throw new AssertionError("host exception swallowed"); }
                        catch (RuntimeException failure) { check(failure == original, "native exception identity preserved"); }
                        check(nativeCalls.get() == 2 && c.count(MONET) == monetCount + 1
                                && c.count(IMMERSIVE) == immersiveCount + 1, "native failure not sent to success observers");
                        int stopped = c.count(closeFirst), alive = c.count(surviving);
                        c.set(closeFirst, false);
                        check(NATIVE.size() == 1 && observers(c.services).subscriptionCount() == 1,
                                "closing one owner preserves other native subscription");
                        invoke(3, nativeCalls);
                        check(nativeCalls.get() == 3 && c.count(closeFirst) == stopped
                                && c.count(surviving) == alive + 1, "closed owner silent and live owner continues");
                        var retired = NATIVE.get(selected);
                        c.set(surviving, false);
                        c.empty();
                        int total = c.count(MONET) + c.count(IMMERSIVE);
                        invoke(retired, 0, nativeCalls, null);
                        check(nativeCalls.get() == 4 && c.count(MONET) + c.count(IMMERSIVE) == total,
                                "late retired native dispatch cannot invoke closed generations");
                    }
                    check(c.failures.isEmpty(), "normal sharing records no failure");
                }
            }
        }
        System.out.println("PASS real RuntimeServices/FeatureContext exact setTo after sharing: both install/close orders x20, one physical hook, read-only callbacks, host once, native failure identity/no notification, independent close and late-generation silence");
    }

    private static void failedCleanupAndInstall() throws Throwable {
        for (boolean lastMonet : List.of(false, true)) {
            try (Case c = new Case(!lastMonet)) {
                String last = lastMonet ? MONET : IMMERSIVE;
                String other = lastMonet ? IMMERSIVE : MONET;
                c.set(other, true); c.set(last, true); c.set(other, false);
                failUnhook = true;
                c.set(last, false);
                check("FAILED".equals(c.registry.states().get(last)), "last failed native cleanup remains visible");
                check(NATIVE.size() == 1 && budget(c.services, "afterSubscriptions").used(last) == 1
                        && budget(c.services, "handles").used(last) == 1
                        && budget(c.services, "handles").used("chat_binding_observers") == 1,
                        "failed last cleanup retains owner and physical budgets");
                check(((RuntimeServices.ModificationTargets) field(c.services, "modifying")).observationSize() == 1,
                        "failed physical target remains reserved");
                int callsBefore = c.count(MONET) + c.count(IMMERSIVE);
                var nativeCalls = new AtomicInteger(); invoke(1, nativeCalls);
                check(nativeCalls.get() == 1 && callsBefore == c.count(MONET) + c.count(IMMERSIVE),
                        "failed cleanup handle is inert for both closed generations");
                int installs = physicalInstalls;
                c.set(other, true);
                check("FAILED".equals(c.registry.states().get(other)) && physicalInstalls == installs,
                        "another owner cannot bypass a poisoned shared target");
                c.values.put(MonetSettings.ENABLED.id(), false);
                c.values.put(ImmersiveSettings.ENABLE.id(), false);
                failUnhook = false;
                c.registry.apply(c.values, 3180L); c.registry.apply(c.values, 3180L);
                c.empty();
                c.set(other, true); c.enabled(other); c.set(other, false); c.empty();
                check(!c.failures.isEmpty(), "native cleanup failure was reported");
            }
        }
        try (Case c = new Case(true)) {
            failInstall = true; c.set(MONET, true);
            check("FAILED".equals(c.registry.states().get(MONET)), "native installation failure visible");
            c.empty();
            failInstall = false; c.set(MONET, true); c.enabled(MONET); c.set(MONET, false); c.empty();
        }
        System.out.println("PASS failed last unhook retains phase/generic/physical reservations, blocks takeover and stays inert until control retry; retry releases all budgets and reopens, native install rollback also releases all");
    }

    public static void main(String[] args) throws Throwable {
        Class<?> tab = Class.forName("com.tencent.mm.ui.LauncherUIBottomTabView", false,
                MonetTabSharingChecks.class.getClassLoader());
        selected = tab.getDeclaredMethod("setTo", int.class);
        check(selected.getReturnType() == void.class && !java.lang.reflect.Modifier.isStatic(selected.getModifiers()),
                "exact retained 3180 instance signature");
        check(definition(MONET).budget().afterTargets() == 1 && definition(IMMERSIVE).budget().afterTargets() == 96,
                "actual owner-specific after declarations retained");
        bothOrders();
        failedCleanupAndInstall();
        System.out.println("Boundary: declaration graph and API102 Chain are JVM doubles. This executes real shared managers only, not either complete renderer, ART, pixels or performance.");
    }
}
