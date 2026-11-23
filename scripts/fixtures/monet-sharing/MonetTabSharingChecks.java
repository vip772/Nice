package com.nice.mm.runtime;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureDefinition;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.feature.ImmersiveSettings;
import com.nice.mm.core.feature.MonetSettings;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.core.lifecycle.SharedHooks;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Actual RuntimeServices/FeatureRegistry/FeatureContext observer sharing, not either renderer.
 * Exact shared targets: retained 3180 LauncherUIBottomTabView.setTo(int), plus platform
 * View.setBackgroundDrawable(Drawable) and View.setBackgroundColor(int), also observed by immersive.
 * The Android/host declaration graph and API102 Chain are explicit JVM doubles; no ART call.
 */
public final class MonetTabSharingChecks {
    private static final String MONET = MonetSettings.ID;
    private static final String IMMERSIVE = ImmersiveSettings.ID;
    private static final Map<Executable, XposedInterface.Hooker> NATIVE = new LinkedHashMap<>();
    private static List<Method> targets = List.of();
    private static Executable failInstallTarget, expectedTarget;
    private static Object expectedArgument;
    private static boolean failUnhook;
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
                if (method.equals(failInstallTarget)) throw new IllegalStateException("injected native installation failure");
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

    private static Object argument(Executable target, int index) {
        Class<?> type = target.getParameterTypes()[0];
        if (type == int.class) return index;
        if (type == android.graphics.drawable.Drawable.class)
            return index == 0 ? null : new android.graphics.drawable.ColorDrawable(0xffededed);
        if (type == android.graphics.Bitmap.class) {
            if (index == 0) return null;
            try { return type.getConstructor(int.class, int.class, int.class).newInstance(1, 1, 0xffabcdef); }
            catch (ReflectiveOperationException failure) { throw new AssertionError("explicit JVM Bitmap declaration", failure); }
        }
        throw new AssertionError("unhandled observer argument: " + type.getName());
    }

    private static void invoke(XposedInterface.Hooker interceptor, Executable target, int index,
                               AtomicInteger nativeCalls, RuntimeException hostFailure) throws Throwable {
        Object input = argument(target, index);
        expectedTarget = target;
        expectedArgument = input;
        var chain = (XposedInterface.Chain) proxy(XposedInterface.Chain.class, (self, operation, values) ->
                switch (operation.getName()) {
                    case "getThisObject" -> null; // declaration-only receiver; no renderer is invoked here
                    case "getExecutable" -> target;
                    case "getArgs" -> Collections.singletonList(input);
                    case "proceed", "proceedWith" -> {
                        nativeCalls.incrementAndGet();
                        if (hostFailure != null) throw hostFailure;
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException(operation.getName());
                });
        interceptor.intercept(chain);
    }

    private static void invokeAll(int index, AtomicInteger nativeCalls) throws Throwable {
        for (Method target : targets) {
            var interceptor = NATIVE.get(target);
            check(interceptor != null, "exact observer target installed: " + target);
            invoke(interceptor, target, index, nativeCalls, null);
        }
    }

    private static void invokeFailureAll(int index, AtomicInteger nativeCalls,
                                         RuntimeException hostFailure) throws Throwable {
        for (Method target : targets) {
            var interceptor = NATIVE.get(target);
            check(interceptor != null, "exact failure target installed: " + target);
            try {
                invoke(interceptor, target, index, nativeCalls, hostFailure);
                throw new AssertionError("host exception swallowed: " + target);
            } catch (RuntimeException failure) {
                check(failure == hostFailure, "native exception identity preserved: " + target);
            }
        }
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

    private static int physicalReservations(RuntimeServices services) throws Exception {
        return ((RuntimeServices.ModificationTargets) field(services, "modifying")).observationSize();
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
                registry.register(definition(id), owner -> {
                    for (Method target : targets) {
                        owner.after(target, call -> {
                            check(target.equals(expectedTarget), "observer is isolated to its exact target");
                            check(call.argumentCount() == 1 && call.argument(0) == expectedArgument,
                                    "native observer preserves exact integer/Drawable/null argument identity");
                            if (target.getParameterTypes()[0] == int.class)
                                check(call.argument(0) instanceof Integer, "native integer argument retained");
                            else if (target.getParameterTypes()[0] == android.graphics.Bitmap.class)
                                 check(call.argument(0) == null || call.argument(0) instanceof android.graphics.Bitmap,
                                         "native Bitmap or null argument retained without content retention");
                             else check(call.argument(0) == null || call.argument(0) instanceof android.graphics.drawable.Drawable,
                                    "native Drawable or null argument retained");
                            check(call.result() == null, "void native result retained");
                            try { call.argument(0, 9); throw new AssertionError("observer changed argument"); }
                            catch (UnsupportedOperationException expected) { }
                            try { call.proceed(); throw new AssertionError("observer repeated host"); }
                            catch (UnsupportedOperationException expected) { }
                            catch (Throwable failure) { throw new AssertionError(failure); }
                            try { call.proceedWith(null, new Object[] {null}); throw new AssertionError("observer repeated host with new input"); }
                            catch (UnsupportedOperationException expected) { }
                            catch (Throwable failure) { throw new AssertionError(failure); }
                            notifications.get(id).incrementAndGet();
                        });
                    }
                });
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
            check(physicalReservations(services) == 0, "physical target exclusion reservation released");
        }

        @Override public void close() throws Exception {
            failInstallTarget = null;
            failUnhook = false;
            registry.close();
            registry.close();
            services.close();
            empty();
        }
    }

    private static void bothOrders() throws Throwable {
        int size = targets.size();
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
                        check(NATIVE.size() == size && physicalInstalls == installs + size,
                                "one physical observer hook per exact target for two owners");
                        check(observers(c.services).pointCount() == size && observers(c.services).subscriptionCount() == size * 2,
                                "two independently charged subscriptions per target");
                        check(budget(c.services, "handles").used(MONET) == size
                                && budget(c.services, "handles").used(IMMERSIVE) == size, "caller handle permits isolated per target");
                        check(budget(c.services, "handles").used("chat_binding_observers") == size,
                                "one shared native physical handle per target");
                        check(budget(c.services, "afterSubscriptions").used(MONET) == size
                                && budget(c.services, "afterSubscriptions").used(IMMERSIVE) == size,
                                "each owner pays exact phase quota for every target");
                        check(physicalReservations(c.services) == size, "every exact physical target retains its exclusion reservation");
                        var nativeCalls = new AtomicInteger();
                        invokeAll(cycle % 4, nativeCalls);
                        check(nativeCalls.get() == size && c.count(MONET) == monetCount + size
                                && c.count(IMMERSIVE) == immersiveCount + size, "host once per target then both success observers");
                        RuntimeException original = new IllegalStateException("native failure sentinel");
                        invokeFailureAll(1, nativeCalls, original);
                        check(nativeCalls.get() == size * 2 && c.count(MONET) == monetCount + size
                                && c.count(IMMERSIVE) == immersiveCount + size, "native failure not sent to success observers");
                        int stopped = c.count(closeFirst), alive = c.count(surviving);
                        c.set(closeFirst, false);
                        check(NATIVE.size() == size && observers(c.services).subscriptionCount() == size,
                                "closing one owner preserves every other native subscription");
                        invokeAll(3, nativeCalls);
                        check(nativeCalls.get() == size * 3 && c.count(closeFirst) == stopped
                                && c.count(surviving) == alive + size, "closed owner silent and live owner continues per target");
                        var retired = new LinkedHashMap<>(NATIVE);
                        c.set(surviving, false);
                        c.empty();
                        int total = c.count(MONET) + c.count(IMMERSIVE);
                        for (Method target : targets) invoke(retired.get(target), target, 0, nativeCalls, null);
                        check(nativeCalls.get() == size * 4 && c.count(MONET) + c.count(IMMERSIVE) == total,
                                "late retired native dispatch cannot invoke closed generations for any target");
                    }
                    check(c.failures.isEmpty(), "normal sharing records no failure");
                }
            }
        }
        System.out.println("PASS real RuntimeServices/FeatureContext setTo + setBackgroundDrawable + setBackgroundColor sharing: both install/close orders x20, five physical hooks/ten independent subscriptions, exact integer/Drawable/Bitmap/null arguments, read-only callbacks, host once per target, native failure identity/no notification, independent close and late-generation silence");
    }

    private static void failedCleanupAndInstall() throws Throwable {
        int size = targets.size();
        for (boolean lastMonet : List.of(false, true)) {
            try (Case c = new Case(!lastMonet)) {
                String last = lastMonet ? MONET : IMMERSIVE;
                String other = lastMonet ? IMMERSIVE : MONET;
                c.set(other, true); c.set(last, true); c.set(other, false);
                failUnhook = true;
                c.set(last, false);
                check("FAILED".equals(c.registry.states().get(last)), "last failed native cleanup remains visible");
                check(NATIVE.size() == size && budget(c.services, "afterSubscriptions").used(last) == size
                        && budget(c.services, "handles").used(last) == size
                        && budget(c.services, "handles").used("chat_binding_observers") == size,
                        "failed last cleanup retains every owner and physical budget");
                check(physicalReservations(c.services) == size, "failed physical targets remain reserved");
                int callsBefore = c.count(MONET) + c.count(IMMERSIVE);
                var nativeCalls = new AtomicInteger(); invokeAll(1, nativeCalls);
                check(nativeCalls.get() == size && callsBefore == c.count(MONET) + c.count(IMMERSIVE),
                        "failed cleanup handles are inert for both closed generations");
                int installs = physicalInstalls;
                c.set(other, true);
                check("FAILED".equals(c.registry.states().get(other)) && physicalInstalls == installs,
                        "another owner cannot bypass poisoned shared targets");
                c.values.put(MonetSettings.ENABLED.id(), false);
                c.values.put(ImmersiveSettings.ENABLE.id(), false);
                failUnhook = false;
                c.registry.apply(c.values, 3180L); c.registry.apply(c.values, 3180L);
                c.empty();
                c.set(other, true); c.enabled(other); c.set(other, false); c.empty();
                check(!c.failures.isEmpty(), "native cleanup failure was reported");
            }
        }
        for (Method target : targets) {
            for (String owner : List.of(MONET, IMMERSIVE)) {
                try (Case c = new Case(true)) {
                    failInstallTarget = target;
                    c.set(owner, true);
                    check("FAILED".equals(c.registry.states().get(owner)), "native installation failure visible at " + target);
                    c.empty();
                    check(!c.failures.isEmpty(), "native installation failure reported at " + target);
                    failInstallTarget = null;
                    c.set(owner, true); c.enabled(owner); c.set(owner, false); c.empty();
                }
            }
        }
        System.out.println("PASS five-target failed last unhook retains phase/generic/physical reservations, blocks takeover and stays inert until control retry; retry releases all budgets and reopens; each of five native install positions x both owners rolls back and reopens with zero residue");
    }

    private static final class ConstructorSource {
        ConstructorSource(Object context, Object attributes) { }
    }
    private static void constructorObservation() throws Throwable {
        Executable target = ConstructorSource.class.getDeclaredConstructor(Object.class, Object.class);
        Object receiver = new ConstructorSource(null, null), context = new Object(), attributes = new Object();
        for (int turn = 0; turn < 20; turn++) {
            List<Throwable> failures = new ArrayList<>();
            RuntimeServices services = new RuntimeServices(api(), failures::add);
            ConfigSchema schema = ConfigSchema.standard();
            try (FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", failures::add)) {
                AtomicInteger callbacks = new AtomicInteger(), calls = new AtomicInteger();
                registry.register(definition(MONET), owner -> owner.after(target, call -> {
                    check(call.receiver() == receiver && call.argumentCount() == 2
                            && call.argument(0) == context && call.argument(1) == attributes,
                            "constructor success observer keeps receiver and both arguments");
                    check(call.result() == null, "constructor void result preserved");
                    callbacks.incrementAndGet();
                }));
                Map<String, Object> values = new HashMap<>(schema.defaults());
                values.put(MonetSettings.ENABLED.id(), true);registry.apply(values, 3180L);
                check("ENABLED".equals(registry.states().get(MONET)), "constructor observer installs through FeatureContext");
                XposedInterface.Hooker hook = NATIVE.get(target);
                check(hook != null, "actual RuntimeServices accepts Constructor executable");
                RuntimeException failure = new RuntimeException("fixture constructor failure");
                for (boolean throwsHost : List.of(false, true)) {
                    var chain = (XposedInterface.Chain) proxy(XposedInterface.Chain.class, (self, operation, args) ->
                            switch (operation.getName()) {
                                case "getThisObject" -> receiver;
                                case "getExecutable" -> target;
                                case "getArgs" -> List.of(context, attributes);
                                case "proceed", "proceedWith" -> {
                                    calls.incrementAndGet();if (throwsHost) throw failure;yield null;
                                }
                                default -> throw new UnsupportedOperationException(operation.getName());
                            });
                    try {
                        hook.intercept(chain);check(!throwsHost, "constructor exception propagates");
                    } catch (RuntimeException caught) {
                        check(throwsHost && caught == failure, "constructor exception identity preserved");
                    }
                }
                check(calls.get() == 2 && callbacks.get() == 1, "host once per constructor, notify only success");
                values.put(MonetSettings.ENABLED.id(), false);registry.apply(values, 3180L);
                var late = (XposedInterface.Chain) proxy(XposedInterface.Chain.class, (self, operation, args) ->
                        switch (operation.getName()) {
                            case "proceed", "proceedWith" -> {calls.incrementAndGet();yield null;}
                            case "getThisObject" -> receiver;
                            case "getArgs" -> List.of(context, attributes);
                            case "getExecutable" -> target;
                            default -> throw new UnsupportedOperationException(operation.getName());
                        });
                hook.intercept(late);
                check(callbacks.get() == 1 && calls.get() == 3, "late closed constructor call preserves host without notification");
                check(NATIVE.isEmpty() && budget(services, "handles").used() == 0
                        && physicalReservations(services) == 0, "constructor close releases actual native and phase budgets");
                check(failures.isEmpty(), "constructor manager path has no hidden failure");
            }
        }
        System.out.println("PASS constructor Executable through production FeatureContext/RuntimeServices/API102: 20 generations, receiver/args, host once, success-only callback, original exception, late call and release; Chain remains a JVM double");
    }
    public static void main(String[] args) throws Throwable {
        Class<?> tab = Class.forName("com.tencent.mm.ui.LauncherUIBottomTabView", false,
                MonetTabSharingChecks.class.getClassLoader());
        targets = List.of(tab.getDeclaredMethod("setTo", int.class),
                android.view.View.class.getDeclaredMethod("setBackgroundDrawable", android.graphics.drawable.Drawable.class),
                android.view.View.class.getDeclaredMethod("setBackgroundColor", int.class),
                 android.widget.ImageView.class.getDeclaredMethod("setImageDrawable", android.graphics.drawable.Drawable.class),
                 android.widget.ImageView.class.getDeclaredMethod("setImageBitmap", android.graphics.Bitmap.class));
        for (Method target : targets) {
            check(target.getReturnType() == void.class && !Modifier.isStatic(target.getModifiers())
                    && Modifier.isPublic(target.getModifiers()), "exact public instance success-observation signature: " + target);
        }
        check(definition(MONET).budget().afterTargets() >= 5
                        && definition(MONET).budget().afterTargets() >= targets.size()
                        && definition(IMMERSIVE).budget().afterTargets() == 96,
                "actual metadata admits five shared targets plus current native Monet-only observers");
        constructorObservation();
        bothOrders();
        failedCleanupAndInstall();
        System.out.println("Boundary: declaration graph and API102 Chain are JVM doubles. This executes real shared managers only, not either complete renderer, ART, pixels or performance.");
    }
}
