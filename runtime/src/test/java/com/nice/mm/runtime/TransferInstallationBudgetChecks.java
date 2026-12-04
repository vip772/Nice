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
    private static void callback(Method target) throws Throwable { callback(target, null); }
    private static void callback(Method target, Object argument) throws Throwable {
        var hook = nativeHooks.get(target);
        check(hook != null, "Surviving target remains installed");
        invoke(hook, target, argument);
    }
    private static void invoke(io.github.libxposed.api.XposedInterface.Hooker hook, Method target, Object argument) throws Throwable {
        int[] calls = {0};
        Object[] parameters = new Object[target.getParameterCount()];
        parameters[0] = argument;
        if (target.getName().equals("c")) parameters[2] = 0;
        Object receiver = java.lang.reflect.Modifier.isStatic(target.getModifiers()) ? null
                : target.getDeclaringClass().getDeclaredConstructor().newInstance();
        Object result = target.getReturnType() == void.class ? null : target.getReturnType().getDeclaredConstructor().newInstance();
        var chain = (io.github.libxposed.api.XposedInterface.Chain) java.lang.reflect.Proxy.newProxyInstance(
                LOADER, new Class<?>[]{io.github.libxposed.api.XposedInterface.Chain.class}, (self, method, arguments) -> {
                    return switch (method.getName()) {
                        case "getArgs" -> java.util.Arrays.asList(parameters);
                        case "getThisObject" -> receiver;
                        case "proceed", "proceedWith" -> { calls[0]++; yield result; }
                        default -> throw new AssertionError(method);
                    };
                });
        check(hook.intercept(chain) == result, "Shared host return preserved");
        check(calls[0] == 1, "Shared host invocation once");
    }
    private static void awaitMessages(FeatureContext context) throws Exception {
        var owner = (com.nice.mm.core.lifecycle.TaskOwner) field(context, FeatureContext.class, "tasks");
        if (owner == null) return;
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
        while (owner.size() != 0 && System.nanoTime() < deadline) Thread.sleep(2);
        check(owner.size() == 0, "Message drain exits within test deadline");
    }
    private static Object transfer(String id, int imageStatus, int seconds, String from, String to, String subtype) throws Exception {
        Class<?> type = Class.forName("pc5.k4");
        var payload = type.getDeclaredConstructor().newInstance();
        var text = Class.forName("pc5.q16").getConstructor(String.class);
        type.getField("m").setInt(payload, imageStatus); type.getField("o").setInt(payload, seconds);
        type.getField("e").set(payload, text.newInstance(from)); type.getField("f").set(payload, text.newInstance(to));
        type.getField("h").set(payload, text.newInstance("<msg><appmsg><wcpayinfo><transcationid>tx" + id +
                "</transcationid><transferid>" + id + "</transferid><payer_username>payer</payer_username>" +
                "<receiver_username>fixture-account</receiver_username><total_fee>250</total_fee>" +
                "<paysubtype>" + subtype + "</paysubtype><transfer_attach>attach</transfer_attach>" +
                "</wcpayinfo></appmsg></msg>"));
        return payload;
    }
    private static Object wrap(Object payload) throws Exception {
        return Class.forName("com.tencent.mm.modelbase.p0").getConstructor(Class.forName("pc5.k4")).newInstance(payload);
    }
    private static Object[] requestArguments(Object request) throws Exception {
        check(request.getClass().getName().equals("com.tencent.mm.plugin.remittance.model.n0"), "Transfer request class");
        return (Object[]) request.getClass().getField("arguments").get(request);
    }
    private static void receipt(Object request, int error) throws Exception {
        Method method = request.getClass().getDeclaredMethod("onGYNetEnd", int.class, String.class, org.json.JSONObject.class);
        var hook = nativeHooks.get(method);
        check(hook != null, "Operation receipt installed");
        int[] calls = {0};
        var chain = (io.github.libxposed.api.XposedInterface.Chain) java.lang.reflect.Proxy.newProxyInstance(
                LOADER, new Class<?>[]{io.github.libxposed.api.XposedInterface.Chain.class}, (self, target, args) -> {
                    return switch (target.getName()) {
                        case "getArgs" -> java.util.List.of(error, "", new org.json.JSONObject());
                        case "getThisObject" -> request;
                        case "proceed", "proceedWith" -> { calls[0]++; yield null; }
                        default -> throw new AssertionError(target);
                    };
                });
        try { hook.intercept(chain); } catch (Throwable failure) { throw new AssertionError(failure); }
        check(calls[0] == 1, "Receipt host method executes once");
    }
    private static void messageFlow(RuntimeServices services, FeatureRegistry registry, Map<String, Object> values,
                                    FeatureContext context, List<Throwable> errors, Method wrapped) throws Exception {
        var direct = Class.forName("com.tencent.mm.plugin.messenger.foundation.a2").getDeclaredMethod("c",
                Class.forName("pc5.k4"), Object.class, int.class, Class.forName("pc5.p35"), Class.forName("tn3.e5"));
        var sent = (List<?>) Class.forName("com.tencent.mm.modelbase.r1").getField("sent").get(null);
        check(sent.isEmpty(), "Installation performed no native send");
        int seconds = (int) (System.currentTimeMillis() / 1000L);
        int expected = 0;
        System.setProperty("nice.transfer.message.flow", "true");
        try {
            for (int imageStatus : new int[]{0, 1, 2, Integer.MAX_VALUE}) {
                for (boolean useWrapper : new boolean[]{false, true}) {
                    String id = "new-" + imageStatus + "-" + useWrapper;
                    var payload = transfer(id, imageStatus, seconds, "payer", "fixture-account", "1");
                    try { callback(useWrapper ? wrapped : direct, useWrapper ? wrap(payload) : payload); }
                    catch (Throwable failure) { throw new AssertionError("Native AddMsg chain", failure); }
                    awaitMessages(context);
                    check(sent.size() == ++expected, "Errors=" + errors + " Fresh transfer reaches native queue independently of image status via both AddMsg entries");
                    var arguments = requestArguments(sent.get(expected - 1));
                    check(arguments[0].equals("tx" + id) && arguments[1].equals(id)
                            && arguments[2].equals(250) && arguments[3].equals("confirm")
                            && arguments[4].equals("payer") && arguments[7].equals("")
                            && arguments[8].equals(0) && arguments[13].equals("attach"), "Production parser to API parameter mapping");
                    check(android.content.ContentResolver.records.size() == expected - 1, "Queue acceptance not counted");
                    receipt(sent.get(expected - 1), 0);
                    awaitMessages(context);
                    receipt(sent.get(expected - 1), 0);
                    awaitMessages(context);
                    check(android.content.ContentResolver.records.size() == expected, "Successful receipt persists once through real writer");
                    // The same event entering the other target must never submit twice.
                    try { callback(useWrapper ? direct : wrapped, useWrapper ? payload : wrap(payload)); }
                    catch (Throwable failure) { throw new AssertionError(failure); }
                    awaitMessages(context);
                    check(sent.size() == expected, "Direct/wrapper duplicate sends once");
                }
            }
            for (int imageStatus : new int[]{0, 1}) {
                var old = transfer("old-" + imageStatus, imageStatus, seconds - 180, "payer", "fixture-account", "1");
                try { callback(wrapped, wrap(old)); callback(direct, old); }
                catch (Throwable failure) { throw new AssertionError(failure); }
                awaitMessages(context);
                check(sent.size() == expected, "Historical transfer stays filtered even when image status is zero");
            }
            for (var ignored : new Object[]{
                    transfer("outgoing", 1, seconds, "fixture-account", "payer", "1"),
                    transfer("complete", 1, seconds, "payer", "fixture-account", "3")}) {
                try { callback(direct, ignored); } catch (Throwable failure) { throw new AssertionError(failure); }
                awaitMessages(context);
                check(sent.size() == expected, "Outgoing/completed transfers remain filtered");
            }
            var group = transfer("group", 1, seconds, "room@chatroom", "fixture-account", "1");
            var content = group.getClass().getField("h").get(group);
            var value = content.getClass().getField("d");
            value.set(content, "payer:\n" + value.get(content));
            try { callback(wrapped, wrap(group)); }
            catch (Throwable failure) { throw new AssertionError(failure); }
            awaitMessages(context);
            check(sent.size() == ++expected, "Group transfer reaches native queue");
            check(requestArguments(sent.get(expected - 1))[7].equals("room@chatroom"), "Group username preserved");
            receipt(sent.get(expected - 1), 7);
            awaitMessages(context);
            check(android.content.ContentResolver.records.size() == expected - 1, "Failed receipt does not record");
            check(errors.isEmpty(), "No message-flow runtime errors");
            var late = nativeHooks.get(direct);
            set(registry, values, TRANSFER, false);
            try { invoke(late, direct, transfer("late", 1, seconds, "payer", "fixture-account", "1")); }
            catch (Throwable failure) { throw new AssertionError(failure); }
            check(sent.size() == expected, "Closed-generation physical callback cannot submit payment");
            allReleased(services);
            System.out.println("PASS production AddMsg payload -> shared Hook -> transfer observer -> freshness/rules/dedup -> transfer API -> native queue: both entries, four image statuses, old messages, outgoing/completed/group, close/late callback, sends=" + expected + "; only host/Android/API102 native chain are fixtures, no device/payment acceptance");
        } finally {
            System.clearProperty("nice.transfer.message.flow");
            sent.clear();
        }
    }
    public static void run() throws Exception {
        Method write = Class.forName("com.tencent.wcdb.compat.SQLiteDatabase").getDeclaredMethod("updateWithOnConflict",
                String.class, android.content.ContentValues.class, String.class, String[].class, int.class);
        Method insert = Class.forName("com.tencent.mm.storage.f9").getDeclaredMethod("Bb",
                Class.forName("com.tencent.mm.storage.e9"), boolean.class);
        Method message = Class.forName("com.tencent.mm.plugin.messenger.foundation.a2").getDeclaredMethod("b",
                Class.forName("com.tencent.mm.modelbase.p0"), Class.forName("pc5.p35"), Class.forName("tn3.e5"));
        // Real full transfer root alone: 5 physical Hooks and complete feedback ownership.
        var errors = new java.util.concurrent.CopyOnWriteArrayList<Throwable>();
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
                check(nativeHooks.size() == 5, "Transfer has five physical targets");
                check(android.os.Handler.class.getField("pendingTimers").getInt(null) == 0, "No business timers during installation");
                long owned = budget(null, RuntimeServices.class, "TRANSFER_HANDLES");
                check(owned > 0 && owned <= 64, "Complete transfer owned-resource budget");
                check(budget(services, RuntimeServices.class, "handles") == 10, "Four subscriptions and five physical targets with shared after ownership");
                check(PaymentMainQueue.open(context[0]).post("fixture-delay", 1000, () -> {}), "Reserve real generation timer");
                check(budget(null, PaymentMainQueue.class, "BUDGET") == 1, "Real timer admitted");
                set(registry, values, TRANSFER, false);
                allReleased(services);
                for (int cycle = 0; cycle < 20; cycle++) {
                    installed[0] = false;
                    set(registry, values, TRANSFER, true);
                    check(installed[0] && nativeHooks.size() == 5 && errors.isEmpty(), "Full transfer reopen");
                    set(registry, values, TRANSFER, false);
                    allReleased(services);
                }
                System.out.println("PASS full production transfer root: physical=5, general-handles=10, owned-handles=" + owned + ", defaults off, real pending timer cleanup and 20 full reopen cycles");
                values.putAll(AutoTransferSettings.patch(values, Map.of(
                        "transfer_notify_system_enable", false, "transfer_notify_toast_enable", false,
                        "transfer_notify_sound_enable", false, "transfer_reply_enable", false)));
                set(registry, values, TRANSFER, true);
                check(errors.isEmpty(), "Message-flow root installed");
                messageFlow(services, registry, values, context[0], errors, message);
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
                        check(nativeHooks.size() == 32, "28 redpacket + three transfer-only + one mention; recall and messages shared");
                        // Five transaction boundaries are billed to database_transaction_sharing,
                        // not to the legacy paymentTargets ledger: 3 writes + 2 messages + 14 UI + 4 scenes.
                        check(nativeHooks.keySet().stream().filter(target ->
                                SharedGroupTransactionTargets.accepts(target, REDPACKET)).count() == 5,
                                "Five exact transaction boundaries use their declared shared owner");
                        check(budget(null, RuntimeServices.class, "paymentTargets") == 23,
                                "Remaining 23 payment targets are billed exactly once");
                        long transferOwned = budget(null, RuntimeServices.class, "TRANSFER_HANDLES");
                        set(registry, values, closeTransferFirst ? TRANSFER : REDPACKET, false);
                        check(nativeHooks.size() == (closeTransferFirst ? 29 : 7), "Independent full feature disable");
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
            for (int position = 1; position <= (redpacket ? 3 : 5); position++) {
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
        System.out.println("PASS transfer/redpacket production installers with real registry/API102/budgets: both enable/disable orders, recall/mention target-owner coexistence, physical=32, independent message survival; every transfer native-install position rolls back with and without redpacket. Recall/mention callbacks and Android/host declarations are explicit fixtures; no device/payment acceptance");
    }
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
