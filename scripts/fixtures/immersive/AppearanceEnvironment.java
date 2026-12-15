package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureEnvironment;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import java.util.HashSet;

/** Candidate runs add only the named display contracts, never the compatibility umbrella. */
final class AppearanceEnvironment {
    private AppearanceEnvironment() {}

    static FeatureEnvironment selected(HostCapability... candidates) {
        var profile = HostProfile.valueOf(System.getProperty("nice.profile"));
        var environment = HostCapabilityManifest.environment(profile);
        if (profile == HostProfile.V8080_3220) {
            if (environment.supports(HostCapability.LEGACY_CONTRACTS)) throw new AssertionError("legacy grant");
            if (Boolean.getBoolean("nice.candidate")) {
                var caps = new HashSet<>(environment.capabilities());
                for (var candidate : candidates) {
                    if (candidate != HostCapability.HOME_BAR_RENDER && candidate != HostCapability.FOUR_PAGE_IMMERSIVE)
                        throw new AssertionError("unexpected candidate");
                    caps.add(candidate);
                }
                System.out.println("ISOLATED 8080 display candidates: " + java.util.List.of(candidates));
                return new FeatureEnvironment(profile, caps);
            }
        }
        System.out.println("PRODUCTION manifest: " + profile);
        return environment;
    }
}
