package com.nice.mm.core.feature;

import com.nice.mm.core.host.HostCapability;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Capability admission and lifecycle remain separate: available never asserts installation. */
public record FeatureStatus(Availability availability, FeatureController.State lifecycle,
                            Set<HostCapability> missingRequired,
                            Map<HostCapability, String> missingOptional, boolean installationRequested) {
    public FeatureStatus(Availability availability, FeatureController.State lifecycle,
                         Set<HostCapability> missingRequired, Map<HostCapability, String> missingOptional) {
        this(availability, lifecycle, missingRequired, missingOptional, true);
    }
    public enum Availability { AVAILABLE, PARTIAL, UNSUPPORTED, INSTALL_FAILED, UNVERIFIED }
    public FeatureStatus {
        Objects.requireNonNull(availability);
        Objects.requireNonNull(lifecycle);
        missingRequired = Set.copyOf(missingRequired);
        missingOptional = Map.copyOf(missingOptional);
    }
    /** Existing status transport retains disabled/waiting states and prioritizes cleanup failure. */
    public String runtimeState() {
        if (lifecycle == FeatureController.State.FAILED || availability == Availability.INSTALL_FAILED) return "FAILED";
        if (lifecycle == FeatureController.State.ENABLED)
            return availability == Availability.PARTIAL ? "PARTIAL" : "ENABLED";
        if (availability == Availability.UNSUPPORTED && installationRequested) return "UNSUPPORTED";
        return lifecycle.name();
    }
}
