package com.nice.mm.runtime;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.AutoRedPacketSettings;
import com.nice.mm.core.feature.AutoTransferSettings;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.runtime.features.transfer.AutoTransferFeature;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.payment.PaymentMainQueue;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

/** Complete production transfer installation, including feedback components; no native payment calls. */
public final class TransferInstallationBudgetChecks {
    private static final String TRANSFER = AutoTransferSettings.ID;
    private static final String REDPACKET = AutoRedPacketSettings.ID;
    private static final ConfigSchema SCHEMA = ConfigSchema.standard();
    private static final ClassLoader LOADER = TransferInstallationBudgetChecks.class.getClassLoader();

    private static Map<String, Object> values(boolean transfer, boolean redpacket) {
        var values = new HashMap<String, Object>(SCHEMA.defaults());
        values.putAll(AutoTransferSettings.patch(values, Map.of("transfer_auto_enable", transfer)));
        values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_auto_enable", redpacket)));
        return values;
    }
    private static void set(FeatureRegistry registry, Map<String, Object> values, String feature, boolean enabled) {
        values.putAll(feature.equals(TRANSFER)
                ? AutoTransferSettings.patch(values, Map.of("transfer_auto_enable", enabled))
                : AutoRedPacketSettings.patch(values, Map.of("hb_auto_enable", enabled)));
        registry.apply(values, 3180);
    }
    private static void directory(RuntimeServices services) throws Exception {
        var capabilities = (HostCapabilities) field(services, RuntimeServices.class, "capabilities");
        capabilities.register(HostDomains.DIRECTORY, () -> HostDirectory.class.getDeclaredConstructor().newInstance());
    }
    private static FeatureRegistry registry(RuntimeServices services, List<Throwable> errors,
                                            Map<String, Object> values, boolean[] installed,
                                            FeatureContext[] context) {
        var registry = new FeatureRegistry(SCHEMA, services, "com.tencent.mm", errors::add);
        for (var definition : FeatureDefinitions.all()) {
            if (definition.id().equals(TRANSFER)) registry.register(definition, owner -> {
                context[0] = owner;
                AutoTransferFeature.install(owner, new android.app.Application());
                installed[0] = true;
            });
            else if (definition.id().equals(REDPACKET)) install(services, registry, definition, values, new boolean[1]);
            else registry.register(definition, owner -> {});
        }
        return registry;
    }
    private static void allReleased(RuntimeServices services) throws Exception {
        released(services);
        check(budget(null, RuntimeServices.class, "TRANSFER_HANDLES") == 0, "Transfer ownership released");
        check(budget(null, PaymentMainQueue.class, "BUDGET") == 0, "All generation timers released");
        check(android.os.Handler.class.getField("pendingTimers").getInt(null) == 0, "No retained platform timers");
    }
    private static void callback(Method target) throws Throwable {
        var hook = nativeHooks.get(target);
        check(hook != null, "Surviving target remains installed");
        int[] calls = {0};
        var chain = (io.github.libxposed.api.XposedInterface.Chain) java.lang.reflect.Proxy.newProxyInstance(
                LOADER, new Class<?>[]{io.github.libxposed.api.XposedInterface.Chain.class}, (self, method, arguments) -> {
                    return switch (method.getName()) {
                        case "getArgs" -> java.util.Collections.nCopies(target.getParameterCount(), null);
                        case "getThisObject" -> null;
                        case "proceed", "proceedWith" -> { calls[0]++; yield null; }
                        default -> throw new AssertionError(method);
                    };
                });
        hook.intercept(chain);
        check(calls[0] == 1, "Shared host invocation once");
    }
    public static void run() throws Exception {
        Method write = Class.forName("com.tencent.wcdb.compat.SQLiteDatabase").getDeclaredMethod("updateWithOnConflict",
                String.class, android.content.ContentValues.class, String.class, String[].class, int.class);
        Method insert = Class.forName("com.tencent.mm.storage.f9").getDeclaredMethod("Bb",
                Class.forName("com.tencent.mm.storage.e9"), boolean.class);
        Method message = Class.forName("com.tencent.mm.plugin.messenger.foundation.a2").getDeclaredMethod("b",
                Class.forName("com.tencent.mm.modelbase.p0"), Class.forName("pc5.p35"), Class.forName("tn3.e5"));
        // Real full transfer root alone: 4 physical Hooks and complete feedback ownership.
        var errors = new ArrayList<Throwable>();
        try (var services = new RuntimeServices(api(), errors::add)) {
            directory(services);
            var values = values(false, false);
            boolean[] installed = {false};
            var context = new FeatureContext[1];
            try (var registry = registry(services, errors, values, installed, context)) {
                registry.apply(values, 3180);
                check(nativeHooks.isEmpty(), "Default disabled installs no business Hooks");
                set(registry, values, TRANSFER, true);
                check(installed[0] && errors.isEmpty(), "Full production root installed");
                check(nativeHooks.size() == 4, "Transfer has four physical targets");
                check(android.os.Handler.class.getField("pendingTimers").getInt(null) == 0, "No business timers during installation");
                long owned = budget(null, RuntimeServices.class, "TRANSFER_HANDLES");
                check(owned > 0 && owned <= 64, "Complete transfer owned-resource budget");
                check(budget(services, RuntimeServices.class, "handles") == 8, "Four subscriptions and four physical targets with shared after ownership");
                check(PaymentMainQueue.open(context[0]).post("fixture-delay", 1000, () -> {}), "Reserve real generation timer");
                check(budget(null, PaymentMainQueue.class, "BUDGET") == 1, "Real timer admitted");
                set(registry, values, TRANSFER, false);
                allReleased(services);
                for (int cycle = 0; cycle < 20; cycle++) {
                    installed[0] = false;
                    set(registry, values, TRANSFER, true);
                    check(installed[0] && nativeHooks.size() == 4 && errors.isEmpty(), "Full transfer reopen");
                    set(registry, values, TRANSFER, false);
                    allReleased(services);
                }
                System.out.println("PASS full production transfer root: physical=4, general-handles=8, owned-handles=" + owned + ", defaults off, real pending timer cleanup and 20 full reopen cycles");
            }
        }
        for (boolean transferFirst : new boolean[]{false, true}) {
            for (boolean closeTransferFirst : new boolean[]{false, true}) {
                errors.clear();
                try (var services = new RuntimeServices(api(), errors::add)) {
                    directory(services);
                    var values = values(false, false);
                    boolean[] installed = {false};
                    var context = new FeatureContext[1];
                    try (var registry = registry(services, errors, values, installed, context);
                         var recall = services.modify(write, "anti_recall", FeatureInvocation::proceed);
                         var mention = services.modify(insert, "mention_extension", FeatureInvocation::proceed)) {
                        registry.apply(values, 3180);
                        set(registry, values, transferFirst ? TRANSFER : REDPACKET, true);
                        set(registry, values, transferFirst ? REDPACKET : TRANSFER, true);
                        check(installed[0] && errors.isEmpty(), "Full production transfer/redpacket co-install");
                        check(nativeHooks.size() == 31, "28 redpacket + two transfer-only + one mention; recall and messages shared");
                        check(budget(null, RuntimeServices.class, "paymentTargets") == 28, "Redpacket target quota unchanged");
                        long transferOwned = budget(null, RuntimeServices.class, "TRANSFER_HANDLES");
                        set(registry, values, closeTransferFirst ? TRANSFER : REDPACKET, false);
                        check(nativeHooks.size() == (closeTransferFirst ? 29 : 6), "Independent full feature disable");
                        try { callback(message); } catch (Throwable failure) { throw new AssertionError("Surviving message owner", failure); }
                        if (!closeTransferFirst) check(budget(null, RuntimeServices.class, "TRANSFER_HANDLES") == transferOwned,
                                "Redpacket close retains transfer resources");
                        set(registry, values, closeTransferFirst ? REDPACKET : TRANSFER, false);
                        check(nativeHooks.size() == 2, "Recall and mention remain active");
                    }
                    allReleased(services);
                    check(errors.isEmpty(), "No compatibility errors");
                }
            }
        }
        // Every new physical installation position fails once; the other feature stays installed.
        for (boolean redpacket : new boolean[]{false, true}) {
            for (int position = 1; position <= (redpacket ? 2 : 4); position++) {
                errors.clear();
                try (var services = new RuntimeServices(api(), errors::add)) {
                    directory(services);
                    var values = values(false, redpacket);
                    boolean[] installed = {false};
                    var context = new FeatureContext[1];
                    try (var registry = registry(services, errors, values, installed, context)) {
                        registry.apply(values, 3180);
                        int baseline = nativeHooks.size();
                        attempts = 0; failAt = position;
                        set(registry, values, TRANSFER, true);
                        failAt = -1;
                        check(!installed[0] && !errors.isEmpty(), "Transfer partial installation must fail");
                        check(nativeHooks.size() == baseline, "Failure rollback preserves existing feature");
                        check(budget(null, RuntimeServices.class, "TRANSFER_HANDLES") == 0, "Failure releases feedback ownership");
                    } finally { failAt = -1; }
                    allReleased(services);
                }
            }
        }
        System.out.println("PASS transfer/redpacket production installers with real registry/API102/budgets: both enable/disable orders, recall/mention target-owner coexistence, physical=31, independent message survival; every transfer native-install position rolls back with and without redpacket. Recall/mention callbacks and Android/host declarations are explicit fixtures; no device/payment acceptance");
    }
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
