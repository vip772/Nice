package com.nice.mm.core.feature;

import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import java.util.Objects;
import java.util.Set;

/** Reviewed capabilities and candidates for local binding are deliberately disjoint. */
public record FeatureEnvironment(HostProfile profile, Set<HostCapability> capabilities,
                                 Set<HostCapability> candidates) {
    public FeatureEnvironment(HostProfile profile, Set<HostCapability> capabilities) {
        this(profile, capabilities, Set.of());
    }
    public FeatureEnvironment {
        Objects.requireNonNull(profile);
        capabilities = Set.copyOf(capabilities);
        candidates = Set.copyOf(candidates);
        if (!capabilities.isEmpty() && !candidates.isEmpty()) throw new IllegalArgumentException("Mixed host evidence");
    }
    /** Permission to resolve the actual target, never proof of a successfully bound contract. */
    public boolean canAttempt(HostCapability capability) {
        return supports(capability) || profile.recognized() && candidates.contains(capability);
    }
    public boolean supports(HostCapability capability) {
        return profile.recognized() && capabilities.contains(Objects.requireNonNull(capability));
    }
    /** Only FeatureRegistry.apply(config,long) may create this fixture compatibility snapshot. */
    static FeatureEnvironment legacyCompatibility() {
        return new FeatureEnvironment(HostProfile.V8078_3180, Set.of(HostCapability.values()));
    }
}
