package com.nice.mm.runtime;

import com.nice.mm.core.feature.AutoRedPacketSettings;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.feature.PaymentConfiguration;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.features.redpacket.core.RedPacketSettings;
import com.nice.mm.runtime.features.redpacket.core.RedPacketState;
import com.nice.mm.runtime.features.redpacket.detect.RedPacketDatabaseHook;
import com.nice.mm.runtime.features.redpacket.detect.RedPacketMessageHook;
import com.nice.mm.runtime.features.redpacket.grab.RedPacketSilentHandler;
import com.nice.mm.runtime.features.redpacket.grab.RedPacketUiAutomator;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.payment.PaymentDirectory;
import com.nice.mm.runtime.host.payment.PaymentMessagePayload;
import com.nice.mm.runtime.host.payment.PaymentNetwork;
import com.nice.mm.runtime.host.payment.PaymentResources;
import com.nice.mm.runtime.host.payment.PaymentSceneTypes;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Executable;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Production Hook installation and budgets; platform and host fixtures are supplied by the script. */
public final class PaymentInstallationBudgetChecks {
    static final Map<Executable, XposedInterface.Hooker> nativeHooks = new HashMap<>();
    static int failAt = -1;
    static Executable failTarget;
    static Executable failUnhookTarget;
    static int attempts;
    private static final Throwable DIAGNOSTIC_FAILURE =
            new IllegalArgumentException("Payment fixture stage", new UnsupportedOperationException("Fixture cause"));

    private static Object proxy(Class<?> type, InvocationHandler action) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, action);
    }
    static XposedInterface api() {
        return (XposedInterface) proxy(XposedInterface.class, (self, method, arguments) -> {
            if (method.getName().equals("getModuleApplicationInfo")) return new android.content.pm.ApplicationInfo();
            if (!method.getName().equals("hook")) throw new AssertionError(method);
            Executable target = (Executable) arguments[0];
            return proxy(XposedInterface.HookBuilder.class, (builder, operation, values) -> {
                if (!operation.getName().equals("intercept")) return builder;
                if (++attempts == failAt || target.equals(failTarget)) throw new IllegalStateException("Installation failure fixture");
                check(!nativeHooks.containsKey(target), "Duplicate native Hook");
                nativeHooks.put(target, (XposedInterface.Hooker) values[0]);
                return proxy(XposedInterface.HookHandle.class, (handle, event, ignored) -> {
                    if (event.getName().equals("unhook")) {
                        if (target.equals(failUnhookTarget)) throw new IllegalStateException("Unhook failure fixture");
                        nativeHooks.remove(target);
                    }
                    if (event.getName().equals("getExecutable")) return target;
                    return null;
                });
            });
        });
    }
    static Object field(Object owner, Class<?> type, String name) throws Exception {
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
    static long budget(Object owner, Class<?> type, String name) throws Exception {
        return ((ResourceBudget) field(owner, type, name)).used();
    }
    private static void stage(RedPacketSettings settings, int targets, int subscriptions) throws Exception {
        settings.getPaymentHooks().requireHealthy();
        check(settings.getPaymentHooks().targetCount() == targets, "Physical target count");
        check(settings.getPaymentHooks().callbackCount() == subscriptions, "Subscription count");
        check(budget(null, PaymentResources.class, "GLOBAL_HOOKS") == subscriptions, "Real subscription budget");
    }
    static void install(RuntimeServices services, FeatureRegistry registry,
                                com.nice.mm.core.feature.FeatureDefinition definition,
                                Map<String, Object> values, boolean[] installed) {
        registry.register(definition, context -> {
            PaymentConfiguration configuration = (PaymentConfiguration) proxy(PaymentConfiguration.class,
                    (self, method, arguments) -> {
                        if (method.getName().equals("snapshot")) return AutoRedPacketSettings.snapshot(values);
                        throw new AssertionError("Installation must not access configuration storage: " + method.getName());
                    });
            var settings = new RedPacketSettings(context, configuration);
            var directory = new PaymentDirectory(context);
            var state = new RedPacketState(context);
            var root = new PaymentResources(context, settings.getPaymentHooks());
            new PaymentResources(context, settings.getPaymentHooks()); // Reply component has no Hooks.
            var database = new RedPacketDatabaseHook(context, PaymentInstallationBudgetChecks.class.getClassLoader(),
                    settings, () -> "fixture-account", (source, xml, sender, talker, url, exclusive) -> {}, null);
            database.directory(directory);
            var message = new RedPacketMessageHook(context,
                    new PaymentMessagePayload(3180, PaymentInstallationBudgetChecks.class.getClassLoader()),
                    settings, () -> "fixture-account", (source, xml, sender, talker, url, exclusive) -> {}, null);
            var ui = new RedPacketUiAutomator(context, PaymentInstallationBudgetChecks.class.getClassLoader(),
                    settings, url -> false, (url, amount, self) -> {}, (url, reason) -> {}, null);
            var silent = new RedPacketSilentHandler(context,
                    new PaymentSceneTypes(3180, PaymentInstallationBudgetChecks.class.getClassLoader()), settings,
                    state, new PaymentNetwork(context, 3180, PaymentInstallationBudgetChecks.class.getClassLoader()),
                    url -> {}, (amount, talker, url) -> {}, (talker, url, sendId, reason) -> {});
            database.install(); stage(settings, 8, 19);
            message.install(); stage(settings, 10, 21);
            ui.install(); stage(settings, 24, 35);
            silent.hookReceiveCallback(); stage(settings, 26, 37);
            silent.hookOpenCallback(); stage(settings, 28, 39);
            database.install(); message.install(); ui.install();
            silent.hookReceiveCallback(); silent.hookOpenCallback(); stage(settings, 28, 39);
            root.reportStage(DIAGNOSTIC_FAILURE);
            installed[0] = true;
        });
    }
    static void released(RuntimeServices services) throws Exception {
        check(nativeHooks.isEmpty(), "Native Hooks released");
        check(budget(services, RuntimeServices.class, "handles") == 0, "General handles released");
        check(budget(null, RuntimeServices.class, "paymentTargets") == 0, "Payment targets released");
        check(budget(null, RuntimeServices.class, "PAYMENT_HANDLES") == 0, "Payment ownership released");
        check(budget(null, PaymentResources.class, "GLOBAL_HOOKS") == 0, "Subscriptions released");
    }
    public static void main(String[] arguments) throws Exception {
        var definition = FeatureDefinitions.all().stream().filter(value -> value.id().equals(AutoRedPacketSettings.ID))
                .findFirst().orElseThrow();
        var schema = FeatureDefinitions.schema(List.of(definition));
        var write = Class.forName("com.tencent.wcdb.compat.SQLiteDatabase").getDeclaredMethod("updateWithOnConflict",
                String.class, android.content.ContentValues.class, String.class, String[].class, int.class);
        for (boolean recallFirst : new boolean[]{true, false}) {
            for (boolean recallClosesFirst : new boolean[]{true, false}) {
                var errors = new ArrayList<Throwable>();
                try (var services = new RuntimeServices(api(), errors::add)) {
                    var capabilities = (HostCapabilities) field(services, RuntimeServices.class, "capabilities");
                    capabilities.register(HostDomains.DIRECTORY, () -> HostDirectory.class.getDeclaredConstructor().newInstance());
                    var values = new HashMap<String, Object>(schema.defaults());
                    values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_auto_enable", true)));
                    var registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
                    boolean[] installed = {false};
                    install(services, registry, definition, values, installed);
                    AutoCloseable recall = recallFirst ? services.modify(write, "anti_recall", call -> call.proceed()) : null;
                    registry.apply(values, 3180);
                    check(installed[0] && errors.isEmpty(), "All Hook components installed");
                    if (!recallFirst) recall = services.modify(write, "anti_recall", call -> call.proceed());
                    check(nativeHooks.size() == 28, "Shared write must not add a native target");
                    if (recallClosesFirst) recall.close();
                    values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_auto_enable", false)));
                    registry.apply(values, 3180);
                    check(nativeHooks.size() == (recallClosesFirst ? 0 : 1), "Independent feature close");
                    recall.close(); released(services);
                    for (int cycle = 0; cycle < 20; cycle++) {
                        installed[0] = false;
                        values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_auto_enable", true, "hb_log_enable", cycle == 0)));
                        registry.apply(values, 3180);
                        check(installed[0] && nativeHooks.size() == 28, "Reopen full installation");
                        check(errors.size() == 1, "Error diagnostics setting controls component reporting");
                        check(errors.get(0) == DIAGNOSTIC_FAILURE,
                                "Diagnostics preserves the exact original throwable, cause and reporting site");
                        values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_auto_enable", false)));
                        registry.apply(values, 3180); released(services);
                    }
                    registry.close();
                }
            }
        }
        // Fail every native target in turn. Aggregate health must abort and release prior components.
        for (int failure = 1; failure <= 28; failure++) {
            var errors = new ArrayList<Throwable>();
            try (var services = new RuntimeServices(api(), errors::add)) {
                var capabilities = (HostCapabilities) field(services, RuntimeServices.class, "capabilities");
                capabilities.register(HostDomains.DIRECTORY, () -> HostDirectory.class.getDeclaredConstructor().newInstance());
                var values = new HashMap<String, Object>(schema.defaults());
                values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_auto_enable", true)));
                var registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
                boolean[] installed = {false};
                install(services, registry, definition, values, installed);
                attempts = 0; failAt = failure;
                registry.apply(values, 3180);
                failAt = -1;
                check(!installed[0] && !errors.isEmpty(), "Failed installation cannot report success");
                registry.close(); released(services);
            } finally { failAt = -1; }
        }
        TransferInstallationBudgetChecks.run();
        System.out.println("PASS: real payment Hook installation compat DB 8/19 -> message 10/21 -> UI 24/35 -> receive 26/37 -> open 28/39 targets/subscriptions; actual 32-target/48-subscription budgets; both recall install/close orders; 20 full reopen cycles per order; diagnostics gate; all 28 native-install failure positions roll back to zero");
    }
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
