package com.nice.mm.core.feature;

import com.nice.mm.core.host.HostCapability;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/** Immutable capability admission metadata; it creates no adapters or resources. */
public record FeatureRequirements(List<CapabilityRequirement> contracts, String migration) {
    /** Old constructors remain usable by the long-version compatibility entrypoint only. */
    public static final FeatureRequirements UNDECLARED = new FeatureRequirements(List.of(), "Undeclared compatibility fixture");
    public FeatureRequirements {
        contracts = List.copyOf(contracts);
        Objects.requireNonNull(migration);
        if (migration.isBlank()) throw new IllegalArgumentException("Capability migration evidence required");
        var seen = new HashSet<HostCapability>();
        for (CapabilityRequirement requirement : contracts)
            if (!seen.add(requirement.capability())) throw new IllegalArgumentException("Duplicate capability requirement");
    }
    public static FeatureRequirements required(String migration, HostCapability... capabilities) {
        return new FeatureRequirements(java.util.Arrays.stream(capabilities)
                .map(CapabilityRequirement::required).toList(), migration);
    }
    public boolean declared() { return contracts.stream().anyMatch(CapabilityRequirement::required); }
}
