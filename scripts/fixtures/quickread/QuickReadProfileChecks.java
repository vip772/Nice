package com.nice.mm.runtime;

import static com.nice.mm.runtime.ForwardChecks.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.ChatUtilityRuntimeChecks.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import java.util.*;

/** Both builds exercise production admission and owner cleanup; the host and directory are synthetic. */
public final class QuickReadProfileChecks {
    static final HostProfile PROFILE = HostProfile.valueOf(System.getProperty("nice.profile"));
    static final FeatureEnvironment ENV = Boolean.getBoolean("nice.candidate")
            ? new FeatureEnvironment(PROFILE, Set.of(HostCapability.DIRECTORY, HostCapability.QUICK_READ))
            : HostCapabilityManifest.environment(PROFILE);

    public static void main(String[] args) throws Throwable {
        String id = QuickReadSettings.ID;
        try (var s = new Session(true)) {
            add(s);
            s.values.put(QuickReadSettings.ENABLED.id(), true);
            for (var denied : List.of(HostCapabilityManifest.environment(HostProfile.UNKNOWN),
                    new FeatureEnvironment(PROFILE, Set.of(HostCapability.DIRECTORY)),
                    new FeatureEnvironment(PROFILE, Set.of(HostCapability.QUICK_READ)))) {
                s.registry.apply(s.values, denied);
                check(s.registry.states().get(id).equals("UNSUPPORTED") && nativeHooks.isEmpty()
                        && s.app.callbacks() == 0, "Rejected before resources");
            }
            attempts = 0;
            failAt = 1;
            try { s.apply(); } finally { failAt = -1; }
            android.os.Handler.drain();
            check(!s.errors.isEmpty() && nativeHooks.isEmpty() && s.app.callbacks() == 0, "Partial install rollback");
            s.errors.clear();
            for (int i = 0; i < 20; i++) {
                s.apply(); healthy(s, id);
                check(nativeHooks.size() == 1 && s.app.callbacks() == 1, "One gesture and one listener");
                s.values.put(QuickReadSettings.ENABLED.id(), false);
                s.apply(); s.pump(); s.apply();
                check(nativeHooks.isEmpty() && s.app.callbacks() == 0
                        && budget(s.services, RuntimeServices.class, "capabilityLeases") == 0, "Exit releases directory");
                s.values.put(QuickReadSettings.ENABLED.id(), true);
            }
        }
        drag();
        operation();
        if (PROFILE == HostProfile.V8080_3220) {
            check(!ENV.supports(HostCapability.LEGACY_CONTRACTS), "No legacy capability");
            Class.forName("com.nice.mm.runtime.QuickReadNativeChecks").getMethod("run").invoke(null);
        }
        System.out.println("PASS quick_read " + PROFILE + (Boolean.getBoolean("nice.candidate") ? " candidate" : " manifest")
                + ": 20 cycles, rejection, rollback, drag, operation and cleanup; JVM doubles");
    }
}
