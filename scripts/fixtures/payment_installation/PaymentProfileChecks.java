package com.nice.mm.runtime;

import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.runtime.features.redpacket.core.AutoRedPacketFeature;
import com.nice.mm.runtime.features.transfer.AutoTransferFeature;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.payment.PaymentMainQueue;
import com.nice.mm.runtime.host.payment.PaymentVideoSender;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import static com.nice.mm.core.host.HostCapability.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

/** Offline only. Exercise both complete production roots in addition to the component budget suite. */
public final class PaymentProfileChecks {
    private static final HostProfile PROFILE = HostProfile.valueOf(System.getProperty("nice.install.profile"));
    static final FeatureEnvironment ENV = HostCapabilityManifest.environment(PROFILE);
    private static final String RED = AutoRedPacketSettings.ID, TRANSFER = AutoTransferSettings.ID;
    private static final ConfigSchema SCHEMA = ConfigSchema.standard();

    private static void check(boolean value, String detail) {
        if (!value) throw new AssertionError(detail);
    }

    private static void releasedAll(RuntimeServices services) throws Exception {
        released(services);
        for (var name : List.of("ownedHandles", "capabilityLeases", "cacheBytes", "cacheEntries", "TRANSFER_HANDLES"))
            check(budget(services, RuntimeServices.class, name) == 0, "Outstanding " + name);
        check(budget(null, PaymentMainQueue.class, "BUDGET") == 0 && android.os.Handler.pendingTimers == 0, "Timers");
        check(budget(null, PaymentVideoSender.class, "BUDGET") == 0, "Video reservations");
    }

    private static void apply(FeatureRegistry registry, Map<String, Object> values, FeatureEnvironment env,
                              Map<String, FeatureContext> installed, List<Throwable> errors, int targets) throws Exception {
        registry.apply(values, env);
        for (var context : installed.values()) if (context.isActive()) TransferInstallationBudgetChecks.awaitMessages(context);
        if (!errors.isEmpty()) throw new AssertionError("Installation or cleanup failure: " + registry.states(), errors.get(0));
        check(nativeHooks.size() == targets, "Physical targets expected=" + targets + ", actual=" + nativeHooks.size()
                + ", states=" + registry.states());
    }

    private static void fullRoots() throws Exception {
        check(PROFILE != HostProfile.V8080_3220 || !ENV.supports(LEGACY_CONTRACTS), "No legacy contracts on 3220");
        check(ENV.capabilities().containsAll(Set.of(DIRECTORY, PAYMENT_AUTO_REDPACKET, PAYMENT_AUTO_TRANSFER)),
                "Both contracts and directory must be published");
        var errors = new CopyOnWriteArrayList<Throwable>();
        var installed = new HashMap<String, FeatureContext>();
        var app = new android.app.Application();
        var values = new HashMap<String, Object>(SCHEMA.defaults());
        values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_auto_enable", true)));
        values.putAll(AutoTransferSettings.patch(values, Map.of("transfer_auto_enable", true)));
        android.content.ContentResolver.config = ConfigCodec.encode(SCHEMA, values, false);
        try (var services = new RuntimeServices(api(), errors::add);
             var registry = new FeatureRegistry(SCHEMA, services, "com.tencent.mm", errors::add)) {
            var caps = (HostCapabilities) field(services, RuntimeServices.class, "capabilities");
            caps.register(HostDomains.DIRECTORY, HostDirectory::new);
            for (var definition : FeatureDefinitions.all()) {
                if (RED.equals(definition.id())) registry.register(definition, owner -> {
                    installed.put(RED, owner);
                    AutoRedPacketFeature.install(owner, app);
                });
                if (TRANSFER.equals(definition.id())) registry.register(definition, owner -> {
                    installed.put(TRANSFER, owner);
                    AutoTransferFeature.install(owner, app);
                });
            }
            var noDirectory = EnumSet.copyOf(ENV.capabilities());
            noDirectory.remove(DIRECTORY);
            for (var env : List.of(HostCapabilityManifest.environment(HostProfile.UNKNOWN),
                    new FeatureEnvironment(PROFILE, noDirectory))) {
                apply(registry, values, env, installed, errors, 0);
                check(installed.isEmpty() && registry.states().equals(Map.of(RED, "UNSUPPORTED", TRANSFER, "UNSUPPORTED")),
                        "Unknown build or missing directory must reject before either installer");
                if (env.profile() == PROFILE) for (var id : List.of(RED, TRANSFER))
                    check(registry.featureStatuses().get(id).missingRequired().equals(Set.of(DIRECTORY)),
                            "Only the mandatory directory is missing: " + id);
                releasedAll(services);
            }
            long redOwned = 0, transferOwned = 0;
            for (int cycle = 0; cycle < 20; cycle++) {
                var missing = cycle % 2 == 0 ? PAYMENT_AUTO_REDPACKET : PAYMENT_AUTO_TRANSFER;
                var survivor = missing == PAYMENT_AUTO_REDPACKET ? TRANSFER : RED;
                var removed = RED.equals(survivor) ? TRANSFER : RED;
                var available = EnumSet.copyOf(ENV.capabilities());
                available.remove(missing);
                var single = new FeatureEnvironment(PROFILE, available);
                int count = RED.equals(survivor) ? 28 : 5;
                apply(registry, values, single, installed, errors, count);
                check(registry.featureStatuses().get(removed).missingRequired().equals(Set.of(missing)), "Specific rejection");
                var active = installed.get(survivor);
                apply(registry, values, ENV, installed, errors, 31);
                check(registry.states().equals(Map.of(RED, "ENABLED", TRANSFER, "ENABLED")), "Both full installers enabled");
                // Both roots own one directory lease and each notification avatar loader owns another.
                var leases = (com.nice.mm.core.lifecycle.ResourceBudget) field(services, RuntimeServices.class, "capabilityLeases");
                check(leases.used() == 4 && leases.used(RED) == 2 && leases.used(TRANSFER) == 2,
                        "Two independent directory leases per root: " + leases.used(RED) + "/" + leases.used(TRANSFER));
                redOwned = budget(null, RuntimeServices.class, "PAYMENT_HANDLES");
                transferOwned = budget(null, RuntimeServices.class, "TRANSFER_HANDLES");
                check(redOwned > 0 && redOwned <= 64 && transferOwned > 0 && transferOwned <= 64,
                        "Full installers stay within their ownership partitions");
                apply(registry, values, single, installed, errors, count);
                check(active == installed.get(survivor) && active.isActive() && !installed.get(removed).isActive(),
                        "Loss of one contract must not reinstall its peer");
                check(leases.used() == 2 && leases.used(survivor) == 2 && leases.used(removed) == 0,
                        "Survivor retains exactly its own two leases");
                apply(registry, values, HostCapabilityManifest.environment(HostProfile.UNKNOWN), installed, errors, 0);
                check(!active.isActive(), "Old generation invalidated");
                releasedAll(services);
            }
            System.out.println("PASS both full payment roots " + PROFILE + " manifest"
                    + ": 20 cycles, 28+5-2=31 targets, owned=" + redOwned + "/" + transferOwned
                    + ", independent capability loss and restore, unknown and missing directory rejected, released to zero");
        }
    }

    public static void main(String[] args) throws Exception {
        fullRoots();
        PaymentInstallationBudgetChecks.main(args);
    }
}
