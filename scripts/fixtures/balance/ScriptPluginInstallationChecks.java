package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

import android.app.Application;
import android.os.*;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.features.plugin.ScriptPluginFeature;
import com.nice.mm.runtime.plugin.HostPluginRuntime;
import com.nice.mm.runtime.plugin.PluginProtocol;

import io.github.libxposed.api.XposedInterface;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/**
 * Real plugin installer, payload adapter, registry and managed hooks; native host/IPC are doubles.
 */
public final class ScriptPluginInstallationChecks {
    private static final Application APP = new Application();
    private static final FeatureDefinition DEFINITION =
            FeatureDefinitions.all().stream()
                    .filter(d -> d.id().equals("script_plugins"))
                    .findFirst()
                    .orElseThrow();
    private static final Method WRAPPED, DIRECT;

    static {
        try {
            Class<?> owner = Class.forName("com.tencent.mm.plugin.messenger.foundation.a2");
            WRAPPED =
                    owner.getDeclaredMethod(
                            "b", com.tencent.mm.modelbase.p0.class, pc5.p35.class, tn3.e5.class);
            DIRECT =
                    owner.getDeclaredMethod(
                            "c",
                            pc5.k4.class,
                            Object.class,
                            int.class,
                            pc5.p35.class,
                            tn3.e5.class);
        } catch (Exception failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    @FunctionalInterface
    private interface NativeCall {
        Object run() throws Throwable;
    }

    private static Object dispatch(
            Method target, Object receiver, Object[] arguments, NativeCall nativeCall)
            throws Throwable {
        XposedInterface.Hooker hook = nativeHooks.get(target);
        if (hook == null) return nativeCall.run();
        AtomicInteger calls = new AtomicInteger();
        XposedInterface.Chain chain =
                (XposedInterface.Chain)
                        Proxy.newProxyInstance(
                                APP.getClassLoader(),
                                new Class<?>[] {XposedInterface.Chain.class},
                                (self, method, args) ->
                                        switch (method.getName()) {
                                            case "getArgs" -> Arrays.asList(arguments);
                                            case "getThisObject" -> receiver;
                                            case "getExecutable" -> target;
                                            case "proceed", "proceedWith" -> {
                                                check(calls.incrementAndGet() == 1);
                                                yield nativeCall.run();
                                            }
                                            default ->
                                                    throw new UnsupportedOperationException(
                                                            method.getName());
                                        });
        return hook.intercept(chain);
    }

    private static void idle(RuntimeServices services) throws Exception {
        var shared = field(services, RuntimeServices.class, "tasks");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        for (; ; ) {
            List<com.nice.mm.core.lifecycle.TaskOwner> owners;
            synchronized (shared) {
                owners =
                        ((Map<?, ?>) field(shared, shared.getClass(), "owners"))
                                .values().stream()
                                        .map(value -> (com.nice.mm.core.lifecycle.TaskOwner) value)
                                        .toList();
            }
            if (owners.stream().allMatch(owner -> owner.size() == 0)) return;
            check(System.nanoTime() < deadline);
            Thread.sleep(1);
        }
    }

    private static void set(Object object, String name, Object value) throws Exception {
        Field field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(object, value);
    }

    private static HostPluginRuntime current() throws Exception {
        Field field = HostPluginRuntime.class.getDeclaredField("current");
        field.setAccessible(true);
        return (HostPluginRuntime) field.get(null);
    }

    private static pc5.k4 payload(String text) {
        pc5.k4 value = new pc5.k4();
        value.e = new pc5.q16("group@chatroom");
        value.f = new pc5.q16("self");
        value.h = new pc5.q16(text);
        value.o = 123;
        return value;
    }

    public static void main(String[] args) throws Throwable {
        Map<String, Object> config = new HashMap<>(ConfigSchema.standard().defaults());
        config.put(ScriptPluginSettings.ENABLED.id(), true);
        for (int cycle = 0; cycle < 20; cycle++) {
            List<Throwable> errors = new CopyOnWriteArrayList<>();
            List<Message> events = new CopyOnWriteArrayList<>();
            try (RuntimeServices services = new RuntimeServices(api(), errors::add);
                    FeatureRegistry registry =
                            new FeatureRegistry(
                                    ConfigSchema.standard(),
                                    services,
                                    "com.tencent.mm",
                                    errors::add)) {
                registry.register(DEFINITION, feature -> ScriptPluginFeature.install(feature, APP));
                registry.apply(config, 3180L);
                if (!(registry.states().get("script_plugins").equals("ENABLED")
                        && nativeHooks.size() == 3 && APP.callbacks() == 1))
                    throw new AssertionError("Plugin installation state=" + registry.states()
                            + " hooks=" + nativeHooks.size() + " callbacks=" + APP.callbacks() + " errors=" + errors);
                HostPluginRuntime runtime = current();
                ((Map<String, String>) field(runtime, HostPluginRuntime.class, "states"))
                        .put("demo", "RUNNING");
                ((Map<String, String>) field(runtime, HostPluginRuntime.class, "tokens"))
                        .put("demo", UUID.randomUUID().toString());
                set(runtime, "running", 1);
                set(
                        runtime,
                        "broker",
                        new Messenger(
                                new Handler(
                                        Looper.getMainLooper(),
                                        message -> {
                                            if (message.what == PluginProtocol.EVENT)
                                                events.add(message);
                                            if (message.what == PluginProtocol.STOP)
                                                try {
                                                    message.replyTo.send(
                                                            Message.obtain(
                                                                    null, PluginProtocol.DRAINED));
                                                } catch (RemoteException failure) {
                                                    throw new AssertionError(failure);
                                                }
                                            return true;
                                        })));
                pc5.k4 value = payload("friend:\nhello");
                AtomicInteger nativeCount = new AtomicInteger();
                Object result =
                        dispatch(
                                WRAPPED,
                                null,
                                new Object[] {new com.tencent.mm.modelbase.p0(value), null, null},
                                () -> {
                                    dispatch(
                                            DIRECT,
                                            new com.tencent.mm.plugin.messenger.foundation.a2(),
                                            new Object[] {value, null, 0, null, null},
                                            () -> {
                                                nativeCount.incrementAndGet();
                                                return null;
                                            });
                                    return "host-result";
                                });
                idle(services);
                if (!result.equals("host-result") || nativeCount.get() != 1 || events.size() != 1) {
                    AssertionError failure =
                            new AssertionError(
                                    "wrapped dispatch result="
                                            + result
                                            + " native="
                                            + nativeCount
                                            + " events="
                                            + events.size());
                    errors.forEach(failure::addSuppressed);
                    throw failure;
                }
                Bundle message = events.get(0).getData();
                check(
                        message.getString("talker", "").equals("group@chatroom")
                                && message.getString("sender", "").equals("friend")
                                && message.getString("content", "").equals("friend:\nhello")
                                && message.getString("createTime", "").equals("123"));
                RuntimeException expected = new IllegalStateException();
                try {
                    dispatch(
                            DIRECT,
                            null,
                            new Object[] {value, null, 0, null, null},
                            () -> {
                                throw expected;
                            });
                    throw new AssertionError();
                } catch (RuntimeException failure) {
                    check(failure == expected);
                }
                idle(services);
                check(events.size() == 1);
                dispatch(
                        DIRECT,
                        null,
                        new Object[] {payload("x".repeat(16385)), null, 0, null, null},
                        () -> null);
                idle(services);
                check(events.size() == 1);
                registry.close();
                idle(services);
                registry.close();
                check(nativeHooks.isEmpty() && APP.callbacks() == 0 && errors.isEmpty());
                released(services);
            }
        }
        for (int position = 1; position <= 3; position++) {
            List<Throwable> errors = new CopyOnWriteArrayList<>();
            try (RuntimeServices services = new RuntimeServices(api(), errors::add);
                    FeatureRegistry registry =
                            new FeatureRegistry(
                                    ConfigSchema.standard(),
                                    services,
                                    "com.tencent.mm",
                                    errors::add)) {
                registry.register(DEFINITION, feature -> ScriptPluginFeature.install(feature, APP));
                attempts = 0;
                failAt = position;
                try {
                    registry.apply(config, 3180L);
                } finally {
                    failAt = -1;
                }
                check(
                        registry.states().get("script_plugins").equals("FAILED")
                                && nativeHooks.isEmpty()
                                && APP.callbacks() == 0
                                && current() == null);
                errors.clear();
                registry.apply(config, 3180L);
                check(registry.states().get("script_plugins").equals("ENABLED"));
                registry.close();
                check(nativeHooks.isEmpty());
                released(services);
            } finally {
                failAt = -1;
            }
        }
        System.out.println(
                "PASS real plugin installer/payload/registry/API102: 3 physical targets,"
                    + " wrapped-to-direct one-event/host-once, detached group sender/time/content,"
                    + " host exception passthrough/no event, oversized refusal, 20 reopen cycles,"
                    + " every native install failure/retry and zero hook/listener residue"
                    + " (platform/host/IPC doubles)");
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
}
