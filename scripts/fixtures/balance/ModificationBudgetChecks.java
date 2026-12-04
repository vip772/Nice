package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureInvocation;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

/** Production physical reservations/native adapter, explicit API102 boundary proxy. */
public final class ModificationBudgetChecks {
    // Keep enough distinct proxy targets for every declared owner plus the overflow probe.
    private static final List<Method> METHODS = java.util.stream.Stream.of(
                    String.class, java.util.Arrays.class, java.util.Collections.class, Math.class,
                    java.math.BigInteger.class, java.math.BigDecimal.class)
            .flatMap(type -> Arrays.stream(type.getDeclaredMethods()))
            .distinct().sorted(Comparator.comparing(Method::toString)).toList();
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private static RuntimeServices.ModificationTargets targets(RuntimeServices s) throws Exception {
        return (RuntimeServices.ModificationTargets) field(s, RuntimeServices.class, "modifying");
    }
    @FunctionalInterface private interface Work { void run() throws Exception; }
    private static void rejected(String reason, Work action) throws Exception {
        try { action.run();throw new AssertionError("Expected " + reason); }
        catch (RejectedExecutionException failure) { check(failure.getClass().getSimpleName().equals(reason), "Wrong refusal: " + failure); }
    }
    private static void partitions() throws Exception {
        try (var s = new RuntimeServices(api(), failure -> { throw new AssertionError(failure); })) {
            var leases = new HashMap<String, List<AutoCloseable>>();int index = 0;
            int total = RuntimeServices.ModificationTargets.LIMITS.values().stream().mapToInt(Integer::intValue).sum();
            check(METHODS.size() > total, "Distinct fixture targets available");
            for (var entry : new TreeMap<>(RuntimeServices.ModificationTargets.LIMITS).entrySet()) {
                var owner = new ArrayList<AutoCloseable>();leases.put(entry.getKey(), owner);
                for (int i = 0; i < entry.getValue(); i++) owner.add(s.modify(METHODS.get(index++), entry.getKey(), FeatureInvocation::proceed));
                Method extra = METHODS.get(index);
                rejected("ModificationCapacityExceeded", () -> s.modify(extra, entry.getKey(), FeatureInvocation::proceed));
                check(targets(s).used(entry.getKey()) == entry.getValue(), "Owner quota retained");
            }
            check(targets(s).size() == total && nativeHooks.size() == total, "Fixed sum bounds all owners");
            Method extra = METHODS.get(index);
            rejected("ModificationOwnerUnsupported", () -> s.modify(extra, "unreviewed_owner", FeatureInvocation::proceed));
            rejected("ModificationTargetConflict", () -> s.modify(METHODS.get(0), "custom_balance", FeatureInvocation::proceed));
            for (var entry : leases.entrySet()) {
                for (AutoCloseable lease : entry.getValue()) {lease.close();lease.close();}
                check(targets(s).used(entry.getKey()) == 0, "Released only this owner");
            }
            check(targets(s).size() == 0, "All physical reservations released");released(s);
        }
        System.out.println("PASS declared physical-owner partitions at exact limits; per-owner overflow cannot spend another partition; unsupported owner/duplicate target refusal; idempotent cleanup");
    }
    private static XposedInterface controlled(CountDownLatch entered, CountDownLatch release, AtomicBoolean failUnhook) {
        XposedInterface delegate = api();
        return (XposedInterface) Proxy.newProxyInstance(XposedInterface.class.getClassLoader(), new Class<?>[]{XposedInterface.class}, (self, call, args) -> {
            Object builder = call.invoke(delegate, args);
            return Proxy.newProxyInstance(XposedInterface.class.getClassLoader(), new Class<?>[]{XposedInterface.HookBuilder.class}, (proxy, action, values) -> {
                if (!action.getName().equals("intercept")) {action.invoke(builder, values);return proxy;}
                if (entered != null) {entered.countDown();check(release.await(3, TimeUnit.SECONDS), "Native install release");}
                Object handle = action.invoke(builder, values);
                return Proxy.newProxyInstance(XposedInterface.class.getClassLoader(), new Class<?>[]{XposedInterface.HookHandle.class}, (h, event, parameters) -> {
                    if (event.getName().equals("unhook") && failUnhook.compareAndSet(true, false)) throw new IllegalStateException("Unhook fixture");
                    return event.invoke(handle, parameters);
                });
            });
        });
    }
    private static void racesAndFailures() throws Exception {
        var entered = new CountDownLatch(1);var release = new CountDownLatch(1);
        var result = new AtomicReference<AutoCloseable>();var failure = new AtomicReference<Throwable>();
        try (var s = new RuntimeServices(controlled(entered, release, new AtomicBoolean()), ignored -> {})) {
            var worker = new Thread(() -> {try {result.set(s.modify(METHODS.get(0), "custom_balance", FeatureInvocation::proceed));} catch (Throwable error) {failure.set(error);}});
            worker.start();check(entered.await(3, TimeUnit.SECONDS), "Native installation entered");
            rejected("ModificationTargetConflict", () -> s.modify(METHODS.get(0), "mention_extension", FeatureInvocation::proceed));
            check(targets(s).size() == 1 && nativeHooks.isEmpty(), "In-flight target already reserved");
            release.countDown();worker.join(3000);check(!worker.isAlive() && failure.get() == null, "Native install completes");
            result.get().close();released(s);check(targets(s).size() == 0, "Race reservations released");
        }
        try (var s = new RuntimeServices(controlled(null, null, new AtomicBoolean(true)), ignored -> {})) {
            var handle = s.modify(METHODS.get(0), "custom_balance", FeatureInvocation::proceed);
            try {handle.close();throw new AssertionError("Expected unhook failure");}catch (IllegalStateException expected) { }
            check(targets(s).used("custom_balance") == 1 && nativeHooks.size() == 1, "Failed unhook remains charged");
            rejected("ModificationTargetConflict", () -> s.modify(METHODS.get(0), "mention_extension", FeatureInvocation::proceed));
            handle.close();handle.close();released(s);check(targets(s).size() == 0, "Successful retry releases physical reservation");
        }
        try (var s = new RuntimeServices(api(), ignored -> {})) {
            attempts = 0;failAt = 1;
            try {s.modify(METHODS.get(0), "custom_balance", FeatureInvocation::proceed);throw new AssertionError("Expected install failure");}
            catch (IllegalStateException expected) { } finally {failAt = -1;}
            check(targets(s).size() == 0, "Install failure returns physical reservation");released(s);
            var leases = new ArrayList<AutoCloseable>();
            for (int i = 0; i < 32; i++) leases.add(s.own("custom_balance", () -> {}));
            try {s.modify(METHODS.get(0), "custom_balance", FeatureInvocation::proceed);throw new AssertionError("Expected handle quota failure");}
            catch (RejectedExecutionException expected) { }
            check(targets(s).size() == 0 && nativeHooks.isEmpty(), "Handle rejection rolls back physical slot");
            for (var lease : leases) lease.close();released(s);
        } finally {failAt = -1;}
        System.out.println("PASS in-flight duplicate reservation, install failure rollback, general-handle refusal rollback, failed unhook retains target/quota until explicit retry");
    }
    public static void main(String[] args) throws Exception { partitions();racesAndFailures(); }
}