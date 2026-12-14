package com.nice.mm.runtime;

import android.app.Application;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.runtime.features.antirecall.AntiRecallFeature;
import com.nice.mm.runtime.features.balance.CustomBalanceFeature;
import com.nice.mm.runtime.features.mention.MentionExtensionFeature;
import com.nice.mm.runtime.features.message.MessageDetailsFeature;
import com.nice.mm.runtime.features.swipe.SwipeQuoteFeature;
import android.os.Handler;
import com.nice.mm.runtime.features.transfer.AutoTransferFeature;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Executable;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

/** Complete production mention/recall/message/transfer/balance and four production redpacket Hook installers.
 * Android, host method bodies, directory data and native API entry remain explicit JVM fixtures. */
public final class BalanceCoexistenceChecks {
    private static final Application APP = new Application();
    private static final List<String> IDS = List.of("mention_extension", "anti_recall", "auto_redpacket", "auto_transfer", "custom_balance", "script_plugins", "message_details", "swipe_quote");
    private static final List<String> OTHERS = IDS.stream().filter(id -> !id.equals(CustomBalanceSettings.ID)).toList();
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static void configure(Map<String, Object> values, String id, boolean enabled) {
        switch (id) {
            case "mention_extension" -> {
                values.put(MentionExtensionSettings.ENABLED.id(), enabled);
                for (var key : List.of(MentionExtensionSettings.ALL, MentionExtensionSettings.HIDDEN,
                        MentionExtensionSettings.EMOJI, MentionExtensionSettings.HIGHLIGHT,
                        MentionExtensionSettings.NOTICE, MentionExtensionSettings.AVATAR)) values.put(key.id(), enabled);
            }
            case "anti_recall" -> {
                values.put(AntiRecallSettings.ENABLED.id(), enabled);
                values.put(AntiRecallSettings.KEEP_SELF.id(), true);
                values.put(AntiRecallSettings.NOTICE.id(), true);
                values.put(AntiRecallSettings.NOTICE_MARKER.id(), true);
            }
            case "auto_redpacket" -> values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_auto_enable", enabled)));
            case "auto_transfer" -> values.putAll(AutoTransferSettings.patch(values, Map.of("transfer_auto_enable", enabled)));
            case "message_details" -> {
                values.put(MessageDetailsSettings.ENABLED.id(), enabled);
                values.put(MessageDetailsSettings.FORMAT.id(), "${time} | ${type}");
            }
            case "swipe_quote" -> { values.put(SwipeQuoteSettings.QUOTE_ENABLED.id(), enabled); values.put(SwipeQuoteSettings.REPEAT_ENABLED.id(), enabled); }
            case "script_plugins" -> values.put(ScriptPluginSettings.ENABLED.id(),enabled);
            case "custom_balance" -> {
                values.put(CustomBalanceSettings.BALANCE_ENABLED.id(), enabled);
                values.put(CustomBalanceSettings.LQT_ENABLED.id(), enabled);
                values.put(CustomBalanceSettings.BALANCE_MODE.id(), "increase");
                values.put(CustomBalanceSettings.BALANCE_AMOUNT.id(), "10.00");
            }
            default -> throw new AssertionError(id);
        }
    }
    private static final class Session implements AutoCloseable {
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final ConfigSchema schema = ConfigSchema.standard();
        final Map<String, Object> values = new HashMap<>(schema.defaults());
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
        Session() throws Exception {
            var capabilities = (HostCapabilities) field(services, RuntimeServices.class, "capabilities");
            capabilities.register(HostDomains.DIRECTORY, () -> HostDirectory.class.getDeclaredConstructor().newInstance());
            for (var definition : FeatureDefinitions.all()) {
                if (!IDS.contains(definition.id())) continue;
                switch (definition.id()) {
                    case "mention_extension" -> registry.register(definition, c -> MentionExtensionFeature.install(c, APP));
                    case "anti_recall" -> registry.register(definition, c -> AntiRecallFeature.install(c, APP));
                    case "auto_redpacket" -> install(services, registry, definition, values, new boolean[1]);
                    case "auto_transfer" -> registry.register(definition, c -> AutoTransferFeature.install(c, APP));
                    case "script_plugins" -> registry.register(definition,c->com.nice.mm.runtime.features.plugin.ScriptPluginFeature.install(c,APP));
                    case "swipe_quote" -> registry.register(definition, c -> SwipeQuoteFeature.install(c, APP));
                    case "message_details" -> registry.register(definition, c -> MessageDetailsFeature.install(c, APP));
                    case "custom_balance" -> registry.register(definition, c -> CustomBalanceFeature.install(c, APP));
                    default -> throw new AssertionError(definition.id());
                }
            }
        }
        void apply() throws Exception { for(int pass=0;pass<3;pass++){ registry.apply(values, 3180);awaitTasks();Handler.drain();Thread.sleep(2); } }
        void awaitTasks() throws Exception {
            var shared = (com.nice.mm.core.lifecycle.SharedTasks) field(services, RuntimeServices.class, "tasks");
            var swipeCleanup = (com.nice.mm.core.lifecycle.SharedTasks) field(null,
                    Class.forName("com.nice.mm.runtime.host.swipe.SwipeFiles"), "CLEANUP");
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
            while (true) {
                java.util.List<com.nice.mm.core.lifecycle.TaskOwner> owners = new ArrayList<>();
                // SwipeFiles owns a separate cleanup lane. Its real exit precedes the
                // next apply retry; general feature-task idleness alone is insufficient.
                for (var pool : List.of(shared, swipeCleanup)) synchronized (pool) {
                    var map = (Map<?, ?>) field(pool, pool.getClass(), "owners");
                    owners.addAll(map.values().stream().map(value -> (com.nice.mm.core.lifecycle.TaskOwner) value).toList());
                }
                if (owners.stream().allMatch(owner -> owner.size() == 0)) return;
                check(System.nanoTime() < deadline, "Startup and swipe cleanup fixture work must actually exit");
                Thread.sleep(1);
            }
        }
        void set(Collection<String> ids, boolean enabled) throws Exception {
            ids.forEach(id -> configure(values, id, enabled));apply();
        }
        void healthy() {
            check(errors.isEmpty(), "Unexpected errors: " + errors + " states=" + registry.states());
            for (String id : IDS) {
                var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
                check(registry.states().get(id).equals(definition.enabledIn(values) ? "ENABLED" : "DISABLED"), "State " + id + " actual=" + registry.states().get(id) + " states=" + registry.states());
            }
        }
        @Override public void close() throws Exception {
            registry.close();awaitTasks();Handler.drain();
            for(int retry=0;retry<100;retry++) {registry.close();Handler.drain();if(APP.callbacks()==0 && budget(services,RuntimeServices.class,"handles")==0)break;Thread.sleep(2);}
            services.close();released(services);
            check(Handler.pending() == 0, "Main callbacks released");
            check(budget(services, RuntimeServices.class, "TRANSFER_HANDLES") == 0, "Transfer ownership released");
            check(budget(services, RuntimeServices.class, "cacheBytes") == 0, "Cache weight released");
            var targets = (RuntimeServices.ModificationTargets) field(services, RuntimeServices.class, "modifying");
            check(targets.size() == 0, "Physical reservations released");
            check(APP.callbacks() == 0, "Application listeners released");
        }
    }
    private static Map<Executable, XposedInterface.Hooker> hooks() { return new HashMap<>(nativeHooks); }
    private static void retains(Map<Executable, XposedInterface.Hooker> previous) {
        previous.forEach((target, hook) -> check(nativeHooks.get(target) == hook, "Other owner's native handle changed: " + target));
    }
    private static void balanceValue(boolean enabled) throws Throwable {
        var ticker = new com.robinhood.ticker.TickerView(APP);ticker.setContentDescription("零钱");
        var text = ticker.getClass().getDeclaredMethod("setText", String.class);
        var animated = ticker.getClass().getDeclaredMethod("d", String.class, boolean.class);
        CustomBalanceRuntimeChecks.dispatch(text, ticker, "100.00");
        check(ticker.getText().equals(enabled ? "110.00" : "100.00"), "Balance setter value");
        CustomBalanceRuntimeChecks.dispatch(animated, ticker, "200.00", true);
        check(ticker.getText().equals(enabled ? "210.00" : "200.00"), "Direct animated setter value");
        check(ticker.animated != enabled, "Enabled balance alone suppresses native animation");
    }
    private static void ordersAndLifecycle() throws Throwable {
        for (boolean balanceFirst : new boolean[]{false, true}) for (boolean balanceClosesFirst : new boolean[]{false, true}) {
            try (var s = new Session()) {
                s.apply();s.healthy();check(nativeHooks.isEmpty(), "All off");
                s.set(balanceFirst ? List.of(CustomBalanceSettings.ID) : OTHERS, true);s.healthy();
                check(nativeHooks.size() == (balanceFirst ? 11 : 76), "Single side fixture target count");
                var original = hooks();s.set(IDS, true);s.healthy();retains(original);
                check(nativeHooks.size() == 87, "Full production combination");balanceValue(true);
                var full = hooks();int installed = attempts;
                s.values.put(ConfigSchema.LOGGING_ENABLED.id(), true);s.apply();s.healthy();
                check(attempts == installed, "General configuration does not reinstall");retains(full);
                var otherHooks = new HashMap<>(full);
                otherHooks.keySet().removeIf(target -> target.getDeclaringClass().getName().matches(
                        "com\\.robinhood\\.ticker\\.TickerView|com\\.tencent\\.mm\\.plugin\\.(wallet_core\\.ui\\.view\\.WcPayMoneyLoadingView|mall\\.ui\\.MallWalletSectionCellView)|com\\.tencent\\.kinda\\.framework\\.WxCrossServices"));
                check(otherHooks.size() == 76, "Existing graph excludes exact balance classes");
                s.values.put(CustomBalanceSettings.BALANCE_AMOUNT.id(), "20.00");s.apply();s.healthy();retains(otherHooks);
                s.values.put(CustomBalanceSettings.BALANCE_AMOUNT.id(), "10.00");s.apply();s.healthy();retains(otherHooks);
                s.set(balanceClosesFirst ? List.of(CustomBalanceSettings.ID) : OTHERS, false);s.healthy();
                check(nativeHooks.size() == (balanceClosesFirst ? 76 : 11), "Independent first close");
                balanceValue(!balanceClosesFirst);s.set(IDS, false);s.healthy();
                check(nativeHooks.isEmpty(), "All physical targets close");
                for (int cycle = 0; cycle < 20; cycle++) {
                    s.set(IDS, true);s.healthy();check(nativeHooks.size() == 87, "Reopen complete graph");
                    s.set(IDS, false);s.healthy();check(nativeHooks.isEmpty(), "Close complete graph");
                }
            }
        }
        System.out.println("PASS complete production installers: both install/close orders, existing=76 / balance=11 / combined=87 fixture targets (message adds 3 unique; swipe adds 7 unique; chat bindings shared), independent config, direct/nested Ticker, 80 full reopen cycles, no hook/cache/handle/listener residue");
    }
    private static void eachExistingFeature() throws Throwable {
        for (String id : OTHERS) for (boolean balanceFirst : new boolean[]{false, true}) {
            try (var s = new Session()) {
                s.set(balanceFirst ? List.of(CustomBalanceSettings.ID) : List.of(id), true);s.healthy();
                var before = hooks();s.set(List.of(id, CustomBalanceSettings.ID), true);s.healthy();retains(before);balanceValue(true);
                s.set(List.of(id), false);s.healthy();check(nativeHooks.size() == 11, "Balance survives " + id + " close");balanceValue(true);
                s.set(List.of(id), true);s.healthy();
                s.set(List.of(CustomBalanceSettings.ID), false);s.healthy();balanceValue(false);
                s.set(List.of(id), false);s.healthy();
            }
        }
        System.out.println("PASS each existing feature with balance: both enable orders, both isolated close paths and retained native-handle identities");
    }
    private static void installationFailures() throws Throwable {
        for (int position = 1; position <= 11; position++) {
            try (var s = new Session()) {
                s.set(OTHERS, true);s.healthy();var baseline = hooks();
                configure(s.values, CustomBalanceSettings.ID, true);attempts = 0;failAt = position;
                try { s.registry.apply(s.values, 3180);s.awaitTasks();Handler.drain(); } finally { failAt = -1; }
                check(s.registry.states().get(CustomBalanceSettings.ID).equals("FAILED"), "Balance failure surfaced");
                check(nativeHooks.equals(baseline), "Failure preserves all 76 existing handles");
                for (String id : OTHERS) check(s.registry.states().get(id).equals("ENABLED"), "Existing state " + id);
                s.errors.clear();s.apply();s.healthy();check(nativeHooks.size() == 87, "Retry after install failure");
            } finally { failAt = -1; }
        }
        for (String id : OTHERS) {
            try (var s = new Session()) {
                s.set(List.of(CustomBalanceSettings.ID), true);s.healthy();var baseline = hooks();
                configure(s.values, id, true);
                failTarget = switch (id) {
                    case "mention_extension" -> Class.forName("com.tencent.mm.storage.f9").getDeclaredMethod("Bb", Class.forName("com.tencent.mm.storage.e9"), boolean.class);
                    case "anti_recall" -> Class.forName("b41.t").getDeclaredMethod("c", String.class, long.class, Class.forName("com.tencent.mm.modelbase.p0"), String.class, String.class, String.class);
                    case "auto_redpacket" -> Class.forName("com.tencent.wcdb.core.Handle").getDeclaredMethod("preparedWithMainStatement", String.class);
                    case "script_plugins" -> Class.forName("com.tencent.mm.plugin.messenger.foundation.a2").getDeclaredMethod("b",Class.forName("com.tencent.mm.modelbase.p0"),Class.forName("pc5.p35"),Class.forName("tn3.e5"));
                    case "message_details" -> android.view.ViewGroup.class.getDeclaredMethod("dispatchTouchEvent", android.view.MotionEvent.class);
                    case "swipe_quote" -> androidx.recyclerview.widget.RecyclerView.class.getDeclaredMethod("onTouchEvent", android.view.MotionEvent.class);
                    case "auto_transfer" -> Class.forName("com.tencent.mm.plugin.remittance.model.h1").getDeclaredMethod("onGYNetEnd", int.class, String.class, org.json.JSONObject.class);
                    default -> throw new AssertionError(id);
                };
                try { s.apply(); } finally { failTarget = null; }
                check(s.registry.states().get(id).equals("FAILED"), "Existing install failure surfaced: " + id);
                check(nativeHooks.equals(baseline), "Failed existing installer preserves balance");balanceValue(true);
                s.errors.clear();s.apply();s.healthy();balanceValue(true);
            } finally { failAt = -1; failTarget = null; }
        }
        System.out.println("PASS 11 balance install failures preserve full existing graph; all seven existing installer failures preserve active balance; successful explicit retry and zero residue");
    }
    private static void targetInventory() throws Exception {
        try (var s = new Session()) {
            s.set(IDS, true);s.healthy();
            var targets = (RuntimeServices.ModificationTargets) field(s.services, RuntimeServices.class, "modifying");
            check(targets.size() + targets.observationSize() == 87 && nativeHooks.size() == 87, "All modifying and observation physical targets match API102 entry");
            check(nativeHooks.keySet().stream().noneMatch(target ->
                    (target.getDeclaringClass().getName().equals("qh0.p") && target.getName().equals("C")) ||
                    (target.getDeclaringClass().getName().equals("x51.q") && target.getName().equals("i"))),
                    "Retired text provenance targets must not be reinstalled by the existing mention modes");
            var usage = new TreeMap<String, Integer>();
            RuntimeServices.ModificationTargets.LIMITS.keySet().forEach(id -> usage.put(id, targets.used(id)));
            System.out.println("FULL_OWNER_USAGE " + usage);
            nativeHooks.keySet().stream().map(Object::toString).sorted().forEach(t -> System.out.println("FULL_TARGET " + t));
        }
    }
    public static void main(String[] arguments) throws Throwable {
        targetInventory();ordersAndLifecycle();eachExistingFeature();installationFailures();
    }
}