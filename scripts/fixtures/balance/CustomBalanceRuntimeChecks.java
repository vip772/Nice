package com.nice.mm.runtime;

import android.app.Application;
import android.content.Context;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.AutoRedPacketSettings;
import com.nice.mm.core.feature.AutoTransferSettings;
import com.nice.mm.core.feature.CustomBalanceSettings;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureDefinition;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.runtime.features.balance.CustomBalanceFeature;
import com.nice.mm.runtime.features.transfer.AutoTransferFeature;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

/** Real installer/registry/RuntimeServices; Android widgets, host bodies and API102 entry are fixtures. */
public final class CustomBalanceRuntimeChecks {
    private static final String ID = CustomBalanceSettings.ID;
    private static final ClassLoader LOADER = CustomBalanceRuntimeChecks.class.getClassLoader();
    private static final ConfigSchema SCHEMA = ConfigSchema.standard();
    private static final FeatureDefinition DEFINITION = FeatureDefinitions.all().stream()
            .filter(value -> value.id().equals(ID)).findFirst().orElseThrow();
    private static final Application APPLICATION = new Application();
    private static final Method TEXT;
    private static final Method MONEY;
    private static final Method SIZE;
    static {
        try {
            TEXT = type("com.robinhood.ticker.TickerView").getDeclaredMethod("setText", String.class);
            MONEY = type("com.tencent.mm.plugin.wallet_core.ui.view.WcPayMoneyLoadingView")
                    .getDeclaredMethod("setMoney", String.class);
            SIZE = TEXT.getDeclaringClass().getDeclaredMethod("setTextSize", float.class);
        } catch (Exception failure) { throw new ExceptionInInitializerError(failure); }
    }
    private static Class<?> type(String name) throws ClassNotFoundException { return Class.forName(name); }
    private static Object nativeCall(Method target, Object receiver, Object[] arguments) throws Throwable {
        try { return target.invoke(receiver, arguments); }
        catch (InvocationTargetException failure) { throw failure.getCause(); }
    }
    private static Object invoke(XposedInterface.Hooker hook, Method target, Object receiver, Object... arguments) throws Throwable {
        int[] executions = {0};
        var chain = (XposedInterface.Chain) Proxy.newProxyInstance(LOADER, new Class<?>[]{XposedInterface.Chain.class},
                (self, method, values) -> switch (method.getName()) {
                    case "getArgs" -> java.util.Arrays.asList(arguments);
                    case "getThisObject" -> receiver;
                    case "proceed", "proceedWith" -> {
                        check(++executions[0] == 1, "Host runs at most once");
                        Object nextReceiver = method.getName().equals("proceedWith") ? values[0] : receiver;
                        Object[] nextArguments = values == null || values.length == 0 ? arguments
                                : (Object[]) values[values.length - 1];
                        yield nativeCall(target, nextReceiver, nextArguments);
                    }
                    default -> throw new AssertionError(method);
                });
        try { return hook.intercept(chain); }
        finally { check(executions[0] == 1, "Host executes once including exceptions"); }
    }
    public static Object dispatch(Method target, Object receiver, Object... arguments) throws Throwable {
        var hook = nativeHooks.get(target);
        return hook == null ? nativeCall(target, receiver, arguments) : invoke(hook, target, receiver, arguments);
    }
    private static Object widget(Method target, String label) throws Exception {
        Object view = target.getDeclaringClass().getConstructor(Context.class).newInstance(APPLICATION);
        ((android.view.View) view).setContentDescription(label);
        return view;
    }
    private static String text(Object view) throws Exception {
        Object ticker = view.getClass() == TEXT.getDeclaringClass() ? view : view.getClass().getField("ticker").get(view);
        return (String) ticker.getClass().getMethod("getText").invoke(ticker);
    }
    private static void configure(Map<String, Object> values, int mask, String mode, String amount) {
        for (int bit = 0; bit < 3; bit++) values.put(CustomBalanceSettings.ACTIVATION_SWITCHES.get(bit).id(), (mask & (1 << bit)) != 0);
        for (var key : List.of(CustomBalanceSettings.BALANCE_MODE, CustomBalanceSettings.LQT_MODE, CustomBalanceSettings.BUSINESS_MODE))
            values.put(key.id(), mode);
        for (var key : List.of(CustomBalanceSettings.BALANCE_AMOUNT, CustomBalanceSettings.LQT_AMOUNT, CustomBalanceSettings.BUSINESS_AMOUNT))
            values.put(key.id(), amount);
    }
    private static FeatureRegistry registry(RuntimeServices services, List<Throwable> errors, FeatureContext[] context) {
        var registry = new FeatureRegistry(SCHEMA, services, "com.tencent.mm", errors::add);
        registry.register(DEFINITION, owner -> { context[0] = owner; CustomBalanceFeature.install(owner, APPLICATION); });
        return registry;
    }
    private static void clean(RuntimeServices services) throws Exception {
        released(services);
        check(budget(services, RuntimeServices.class, "cacheBytes") == 0, "Balance cache released");
    }
    private static void basicBehavior() throws Throwable {
        var errors = new ArrayList<Throwable>();
        try (var services = new RuntimeServices(api(), errors::add)) {
            var context = new FeatureContext[1];
            var values = new HashMap<String, Object>(SCHEMA.defaults());
            try (var registry = registry(services, errors, context)) {
                registry.apply(values, 3180); check(nativeHooks.isEmpty(), "Defaults off");
                for (int mask = 1; mask < 8; mask++) {
                    configure(values, mask, "increase", "10.00"); registry.apply(values, 3180);
                    check(nativeHooks.size() == 11 && errors.isEmpty(), "Eleven exact 3180 balance targets");
                    for (int account = 0; account < 3; account++) {
                        Object ticker = widget(TEXT, List.of("零钱", "零钱通", "经营账户").get(account));
                        // Native controls finish text metrics only after attachment for LQT/business.
                        var parent = new android.view.ViewGroup(APPLICATION);parent.addView((android.view.View) ticker);
                        dispatch(SIZE, ticker, 30f);
                        dispatch(TEXT, ticker, "￥100.00元");
                        String expected = (mask & (1 << account)) == 0 ? "￥100.00元" : "￥110.00元";
                        check(text(ticker).equals(expected), "Independent account switch: " + mask + "/" + account + "/" + text(ticker));
                        dispatch(TEXT, ticker, text(ticker));
                        check(text(ticker).equals(expected), "Rendered setter input never adds twice");
                    }
                }
                for (String mode : List.of("fixed", "increase", "decrease")) {
                    configure(values, 7, mode, "10.25");registry.apply(values, 3180);
                    Object money = widget(MONEY, "零钱");
                    dispatch(MONEY, money, "￥100.50元");
                    check(text(money).equals("￥" + switch(mode) {
                        case "fixed" -> "10.25";case "increase" -> "110.75";default -> "90.25";
                    } + "元"), "Nested WcPay->e->f->Ticker applies arithmetic once");
                    check(money.getClass().getField("calls").getInt(money) == 3, "All nested native setters execute");
                    dispatch(MONEY, money, text(money));
                    check(text(money).equals("￥" + switch(mode) {
                        case "fixed" -> "10.25";case "increase" -> "110.75";default -> "90.25";
                    } + "元"), "Repeated outer native display remains stable");
                    var cellType = type("com.tencent.mm.plugin.mall.ui.MallWalletSectionCellView");
                    Object cell = cellType.getConstructor(Context.class).newInstance(APPLICATION);
                    var cellMethod = cellType.getDeclaredMethod("c", type("pc5.zr6"), org.json.JSONObject.class,
                            boolean.class, String.class, boolean.class, type("ad1.z0"), type("com.tencent.mm.plugin.wallet_core.utils.j2"));
                    for (String kind : List.of("balance_cell", "lqt_cell", "unrelated")) {
                        Object item = type("pc5.zr6").getConstructor(String.class).newInstance(kind);
                        dispatch(cellMethod, cell, item, null, false, "100.50", false, null, null);
                        check(cellType.getField("amount").get(cell).equals(kind.equals("unrelated") ? "100.50" : switch(mode) {
                            case "fixed" -> "10.25";case "increase" -> "110.75";default -> "90.25";
                        }), "Mall card kind and amount mode");
                    }
                    var crossType = type("com.tencent.kinda.framework.WxCrossServices");
                    Object cross = crossType.getConstructor().newInstance();
                    var entry = crossType.getDeclaredMethod("startLqtDetailUseCaseWithBalanceInMMProcess", Context.class, long.class);
                    check(Boolean.TRUE.equals(dispatch(entry, cross, APPLICATION, 10050L)), "Host Boolean result preserved");
                    check(crossType.getField("cents").getLong(cross) == switch(mode) {
                        case "fixed" -> 1025;case "increase" -> 11075;default -> 9025;
                    }, "LQT cents conversion");
                }
                configure(values, 7, "increase", "10.00");registry.apply(values, 3180);
                Object ticker = widget(TEXT, "零钱");
                ticker.getClass().getField("failNext").setBoolean(ticker, true);
                boolean hostFailed = false;
                try { dispatch(TEXT, ticker, "100.00"); } catch (IllegalArgumentException expected) { hostFailed = true; }
                check(hostFailed && ticker.getClass().getField("textCalls").getInt(ticker) == 1, "Host error propagates without replay");
                dispatch(TEXT, ticker, "200.00");check(text(ticker).equals("210.00"), "Exception clears thread frames");
                var late = nativeHooks.get(TEXT);
                configure(values, 0, "increase", "10.00");registry.apply(values, 3180);clean(services);
                invoke(late, TEXT, ticker, "300.00");check(text(ticker).equals("300.00"), "Closed callback preserves native input");
                for (int cycle = 0; cycle < 20; cycle++) {
                    configure(values, 1, "increase", "10.00");registry.apply(values, 3180);
                    check(nativeHooks.size() == 11, "Reopen target count");
                    configure(values, 0, "increase", "10.00");registry.apply(values, 3180);clean(services);
                }
                check(errors.isEmpty(), "No module behavior errors: " + errors);
            }
        }
        System.out.println("PASS real balance installer: 11 exact host targets; 7 active account combinations; 3 amount modes; nested setters/replayed displays, mall kind, LQT cents, host-once/error, late callback, 20 reopen cycles and zero cache/handle residue");
    }
    private static void failuresAndCapacity() throws Exception {
        for (int fail = 1; fail <= 11; fail++) {
            var errors = new ArrayList<Throwable>();
            try (var services = new RuntimeServices(api(), errors::add)) {
                var values = new HashMap<String, Object>(SCHEMA.defaults());configure(values, 1, "fixed", "1.00");
                try (var registry = registry(services, errors, new FeatureContext[1])) {
                    attempts = 0;failAt = fail;registry.apply(values, 3180);failAt = -1;
                    check(registry.states().get(ID).equals("FAILED") && !errors.isEmpty(), "Failed install reported");clean(services);
                } finally { failAt = -1; }
            }
        }
        var errors = new ArrayList<Throwable>();
        try (var services = new RuntimeServices(api(), errors::add)) {
            var values = new HashMap<String, Object>(SCHEMA.defaults());configure(values, 1, "fixed", "1.00");
            var cache = services.<String, String>cache(ID);cache.put("capacity", "occupied", 1024 * 1024);
            try (var registry = registry(services, errors, new FeatureContext[1])) {
                registry.apply(values, 3180);check(nativeHooks.isEmpty() && !errors.isEmpty(), "Cache rejection precedes Hook installation");
                cache.close();errors.clear();registry.apply(values, 3180);check(nativeHooks.size() == 11 && errors.isEmpty(), "Retry after cache capacity released");
            } finally {cache.close();}
            clean(services);
        }
        System.out.println("PASS every balance native-install failure (1..11) rolls back; cache quota rejection before install and clean retry");
    }
    private static void coexistence() throws Throwable {
        for (boolean balanceFirst : new boolean[]{false, true}) for (boolean balanceClosesFirst : new boolean[]{false, true}) {
            var errors = new ArrayList<Throwable>();
            try (var services = new RuntimeServices(api(), errors::add)) {
                var capabilities = (HostCapabilities) field(services, RuntimeServices.class, "capabilities");
                capabilities.register(HostDomains.DIRECTORY, () -> HostDirectory.class.getDeclaredConstructor().newInstance());
                var values = new HashMap<String, Object>(SCHEMA.defaults());
                try (var registry = registry(services, errors, new FeatureContext[1])) {
                    var transfer = FeatureDefinitions.all().stream().filter(d -> d.id().equals(AutoTransferSettings.ID)).findFirst().orElseThrow();
                    registry.register(transfer, owner -> AutoTransferFeature.install(owner, APPLICATION));
                    var redpacket = FeatureDefinitions.all().stream().filter(d -> d.id().equals(AutoRedPacketSettings.ID)).findFirst().orElseThrow();
                    install(services, registry, redpacket, values, new boolean[1]);
                    var write = type("com.tencent.wcdb.compat.SQLiteDatabase").getDeclaredMethod("updateWithOnConflict", String.class,
                            android.content.ContentValues.class, String.class, String[].class, int.class);
                    var insert = type("com.tencent.mm.storage.f9").getDeclaredMethod("Bb", type("com.tencent.mm.storage.e9"), boolean.class);
                    try (var recall = services.modify(write, "anti_recall", FeatureInvocation::proceed);
                         var mention = services.modify(insert, "mention_extension", FeatureInvocation::proceed)) {
                        configure(values, balanceFirst ? 1 : 0, "increase", "10.00");
                        values.putAll(AutoTransferSettings.patch(values, Map.of("transfer_auto_enable", !balanceFirst)));
                        values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_auto_enable", !balanceFirst)));
                        registry.apply(values, 3180);
                        int baseline = nativeHooks.size();
                        check(baseline == (balanceFirst ? 13 : 32), "Single side baseline: " + baseline + " states=" + registry.states() + " errors=" + errors);
                        configure(values, 1, "increase", "10.00");
                        values.putAll(AutoTransferSettings.patch(values, Map.of("transfer_auto_enable", true)));
                        values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_auto_enable", true)));
                        registry.apply(values, 3180);
                        check(nativeHooks.size() == 43 && errors.isEmpty(), "Full transfer/redpacket plus recall/mention owners plus balance");
                        // An unrelated configuration change does not reinstall any other feature.
                        int installed = attempts;values.put(ConfigSchema.LOGGING_ENABLED.id(), true);registry.apply(values, 3180);
                        check(attempts == installed, "Unrelated setting leaves feature generations intact");
                        long transferOwned = budget(null, RuntimeServices.class, "TRANSFER_HANDLES");
                        if (balanceClosesFirst) configure(values, 0, "increase", "10.00");
                        else {
                            values.putAll(AutoTransferSettings.patch(values, Map.of("transfer_auto_enable", false)));
                            values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_auto_enable", false)));
                        }
                        registry.apply(values, 3180);
                        check(nativeHooks.size() == (balanceClosesFirst ? 32 : 13), "Independent close retains other target graph");
                        if (balanceClosesFirst) check(budget(null, RuntimeServices.class, "TRANSFER_HANDLES") == transferOwned, "Balance never clears transfer ownership");
                        else {Object ticker = widget(TEXT, "零钱");dispatch(TEXT, ticker, "100.00");check(text(ticker).equals("110.00"), "Balance survives payment feature close");}
                        configure(values, 0, "fixed", "0.00");
                        values.putAll(AutoTransferSettings.patch(values, Map.of("transfer_auto_enable", false)));
                        values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_auto_enable", false)));
                        registry.apply(values, 3180);check(nativeHooks.size() == 2, "Recall/mention ownership survives balance/payment shutdown");
                    }
                }
                clean(services);
            }
        }
        System.out.println("PASS real balance + full transfer + four redpacket Hook installers + recall/mention target owners: both install/close orders, 43 physical targets; owner partitions, independent configuration and cleanup. Recall/mention bodies are pass-through fixtures");
    }
    private static void coexistenceFailureRollback() throws Throwable {
        for (int position=1;position<=11;position++) {
            var errors = new ArrayList<Throwable>();
            try(var services=new RuntimeServices(api(),errors::add)) {
                var capabilities=(HostCapabilities)field(services,RuntimeServices.class,"capabilities");
                capabilities.register(HostDomains.DIRECTORY,()->HostDirectory.class.getDeclaredConstructor().newInstance());
                var values=new HashMap<String,Object>(SCHEMA.defaults());
                values.putAll(AutoTransferSettings.patch(values,Map.of("transfer_auto_enable",true)));
                values.putAll(AutoRedPacketSettings.patch(values,Map.of("hb_auto_enable",true)));
                try(var registry=registry(services,errors,new FeatureContext[1])) {
                    registry.register(FeatureDefinitions.all().stream().filter(d->d.id().equals(AutoTransferSettings.ID)).findFirst().orElseThrow(),
                            owner->AutoTransferFeature.install(owner,APPLICATION));
                    install(services,registry,FeatureDefinitions.all().stream().filter(d->d.id().equals(AutoRedPacketSettings.ID)).findFirst().orElseThrow(),values,new boolean[1]);
                    registry.apply(values,3180);check(nativeHooks.size()==31&&errors.isEmpty(),"Existing payment installers active");
                    var baseline=new HashMap<>(nativeHooks);
                    configure(values,1,"fixed","10.00");attempts=0;failAt=position;registry.apply(values,3180);failAt=-1;
                    check(nativeHooks.equals(baseline)&&registry.states().get(ID).equals("FAILED"),"Failed balance leaves existing native handles identical");
                    check(registry.states().get(AutoTransferSettings.ID).equals("ENABLED")&&registry.states().get(AutoRedPacketSettings.ID).equals("ENABLED"),"Existing features remain enabled");
                } finally {failAt=-1;}
                clean(services);
            }
        }
        System.out.println("PASS all 11 balance installation failures with active transfer/redpacket preserve existing Hook handle identities and states");
    }
    private static XposedInterface controlledApi(CountDownLatch installing, CountDownLatch releaseInstall,
                                                AtomicReference<Method> failUnhook, java.util.concurrent.atomic.AtomicBoolean once) {
        XposedInterface delegate = api();
        return (XposedInterface) Proxy.newProxyInstance(LOADER, new Class<?>[]{XposedInterface.class}, (self, call, arguments) -> {
            Object builder = call.invoke(delegate, arguments);
            Method target = (Method) arguments[0];
            return Proxy.newProxyInstance(LOADER, new Class<?>[]{XposedInterface.HookBuilder.class}, (proxy, action, values) -> {
                if (!action.getName().equals("intercept")) { action.invoke(builder, values);return proxy; }
                if (installing != null && once.compareAndSet(false, true)) {
                    installing.countDown();check(releaseInstall.await(3, TimeUnit.SECONDS), "Installation release deadline");
                }
                Object handle = action.invoke(builder, values);
                return Proxy.newProxyInstance(LOADER, new Class<?>[]{XposedInterface.HookHandle.class}, (proxyHandle, operation, params) -> {
                    if (operation.getName().equals("unhook") && target.equals(failUnhook.get()) && once.compareAndSet(false, true))
                        throw new IllegalStateException("Unhook failure fixture");
                    return operation.invoke(handle, params);
                });
            });
        });
    }
    private static void cleanupFailureAndRaces() throws Throwable {
        var errors = new java.util.concurrent.CopyOnWriteArrayList<Throwable>();
        var unhookTarget = new AtomicReference<Method>(TEXT);
        var once = new java.util.concurrent.atomic.AtomicBoolean();
        try (var services = new RuntimeServices(controlledApi(null, null, unhookTarget, once), errors::add)) {
            var values = new HashMap<String, Object>(SCHEMA.defaults());configure(values, 1, "fixed", "1.00");
            try (var registry = registry(services, errors, new FeatureContext[1])) {
                registry.apply(values, 3180);check(nativeHooks.size() == 11, "Unhook case installed");
                var late = nativeHooks.get(TEXT);
                configure(values, 0, "fixed", "1.00");registry.apply(values, 3180);
                check(registry.states().get(ID).equals("FAILED") && nativeHooks.size() == 1, "Failed uninstall stays owned");
                check(budget(services, RuntimeServices.class, "handles") == 1, "Failed native target stays charged");
                Object ticker = widget(TEXT, "零钱");invoke(late, TEXT, ticker, "100.00");
                check(text(ticker).equals("100.00"), "Failed-uninstall callback already inactive");
                registry.apply(values, 3180);clean(services);
                check(registry.states().get(ID).equals("DISABLED"), "Explicit close retries failed native target");
            }
        }
        errors.clear();
        try (var services = new RuntimeServices(api(), errors::add)) {
            var values = new HashMap<String, Object>(SCHEMA.defaults());configure(values, 1, "increase", "10.00");
            try (var registry = registry(services, errors, new FeatureContext[1])) {
                registry.apply(values, 3180);
                var started = new CountDownLatch(1);var release = new CountDownLatch(1);
                Object ticker = widget(TEXT, "零钱");
                var hook = nativeHooks.get(TEXT);var failure = new AtomicReference<Throwable>();
                var worker = new Thread(() -> {
                    try {
                        var chain = (XposedInterface.Chain) Proxy.newProxyInstance(LOADER, new Class<?>[]{XposedInterface.Chain.class},
                                (proxy, call, parameters) -> switch(call.getName()) {
                                    case "getArgs" -> List.of("100.00");case "getThisObject" -> ticker;
                                    case "proceed" -> {
                                        started.countDown();check(release.await(3, TimeUnit.SECONDS), "Inflight release deadline");
                                        yield nativeCall(TEXT, ticker, (Object[]) parameters[0]);
                                    }
                                    default -> throw new AssertionError(call);
                                });
                        hook.intercept(chain);
                    } catch(Throwable problem) {failure.set(problem);}
                });
                worker.start();check(started.await(3, TimeUnit.SECONDS), "Inflight callback entered");
                configure(values, 0, "fixed", "0.00");registry.apply(values, 3180);clean(services);
                release.countDown();worker.join(3000);
                check(!worker.isAlive() && failure.get() == null, "Inflight callback finishes and clears thread frames after close");
                check(errors.isEmpty(), "Close race has no module errors");
            }
        }
        // Close while API installation is in flight; generation ownership receives the late handle.
        errors.clear();var installing = new CountDownLatch(1);var release = new CountDownLatch(1);
        var failure = new AtomicReference<Throwable>();
        try (var services = new RuntimeServices(controlledApi(installing, release, new AtomicReference<>(),
                new java.util.concurrent.atomic.AtomicBoolean()), errors::add)) {
            var values = new HashMap<String, Object>(SCHEMA.defaults());configure(values, 1, "fixed", "1.00");
            var registry = registry(services, errors, new FeatureContext[1]);
            var worker = new Thread(() -> {try{registry.apply(values, 3180);}catch(Throwable problem){failure.set(problem);}});
            worker.start();check(installing.await(3, TimeUnit.SECONDS), "Install race entered");
            var closer = new Thread(registry::close);closer.start();release.countDown();worker.join(3000);closer.join(3000);
            check(!worker.isAlive() && !closer.isAlive() && failure.get() == null, "Install/close serialized without leaked late handles");
            clean(services);check(errors.isEmpty(), "Install close race errors");
        }
        System.out.println("PASS failed unhook retains quota and inactive callback until retry; callback-close and install-close races release all handles/cache");
    }
    private static void boundedState() throws Throwable {
        var errors = new ArrayList<Throwable>();
        try (var services = new RuntimeServices(api(), errors::add)) {
            var values = new HashMap<String, Object>(SCHEMA.defaults());configure(values, 1, "fixed", "10.00");
            var context = new FeatureContext[1];
            try (var registry = registry(services, errors, context)) {
                registry.apply(values, 3180);
                var retained = new ArrayList<Object>();
                for(int index=0;index<64;index++) {
                    Object ticker = widget(TEXT, "零钱");retained.add(ticker);dispatch(TEXT, ticker, "100.00");
                    check(text(ticker).equals("10.00"), "Within view state quota");
                }
                Object rejected = widget(TEXT, "零钱");dispatch(TEXT, rejected, "100.00");
                check(text(rejected).equals("100.00") && errors.size() == 1, "65th live view preserves host and reports capacity");
                dispatch(TEXT, retained.get(0), "200.00");check(text(retained.get(0)).equals("10.00"), "Existing live state never evicted");
                Object oversized = widget(TEXT, "零钱");String source = "1".repeat(257);dispatch(TEXT, oversized, source);
                check(text(oversized).equals(source) && errors.size() == 1, "Oversized input preserves host without state allocation");
                configure(values, 0, "fixed", "0.00");registry.apply(values, 3180);clean(services);
            }
        }
        System.out.println("PASS weak state capacity=64, no live-state eviction, host-preserving overflow, maximum input=256 and zero retained cache after close");
    }
    public static void main(String[] arguments) throws Throwable {
        basicBehavior();failuresAndCapacity();coexistence();coexistenceFailureRollback();cleanupFailureAndRaces();boundedState();
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
