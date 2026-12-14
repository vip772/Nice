package com.nice.mm.core.feature;

import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import java.util.Objects;
import java.util.Set;

/** Supplied by a verified runtime manifest; a profile alone does not supply any contracts. */
public record FeatureEnvironment(HostProfile profile, Set<HostCapability> capabilities) {
    public FeatureEnvironment {
        Objects.requireNonNull(profile);
        capabilities = Set.copyOf(capabilities);
    }
    public boolean supports(HostCapability capability) {
        return profile.recognized() && capabilities.contains(Objects.requireNonNull(capability));
    }
    /** Only FeatureRegistry.apply(config,long) may create this fixture compatibility snapshot. */
    static FeatureEnvironment legacyCompatibility() {
        return new FeatureEnvironment(HostProfile.V8078_3180, Set.of(HostCapability.values()));
    }
}
