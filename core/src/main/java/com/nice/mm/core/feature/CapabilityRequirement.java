package com.nice.mm.core.feature;

import com.nice.mm.core.host.HostCapability;
import java.util.Objects;

/** A required contract or an optional contract with an explicit missing-behavior contract. */
public record CapabilityRequirement(HostCapability capability, boolean required, String missingBehavior) {
    public CapabilityRequirement {
        Objects.requireNonNull(capability);
        Objects.requireNonNull(missingBehavior);
        if (required ? !missingBehavior.isEmpty() : missingBehavior.isBlank())
            throw new IllegalArgumentException("Optional capability requires missing behavior");
    }
    public static CapabilityRequirement required(HostCapability capability) {
        return new CapabilityRequirement(capability, true, "");
    }
    public static CapabilityRequirement optional(HostCapability capability, String missingBehavior) {
        return new CapabilityRequirement(capability, false, missingBehavior);
    }
}
