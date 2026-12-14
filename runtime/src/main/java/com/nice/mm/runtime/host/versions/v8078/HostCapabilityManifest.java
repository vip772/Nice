package com.nice.mm.runtime.host.versions.v8078;

import com.nice.mm.core.feature.FeatureEnvironment;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import java.util.Set;

/** Source-backed contracts for the registered APK. Installers still validate each used member.
 * LEGACY_CONTRACTS marks existing adapters awaiting incremental extraction, not a generic ABI.
 * These are compatibility declarations, distinct from HostCapabilities' owned service leases. */
public final class HostCapabilityManifest {
    private HostCapabilityManifest() { }
    public static FeatureEnvironment environment(HostProfile profile) {
        return new FeatureEnvironment(profile, profile == HostProfile.V8078_3180 ? Set.of(
                HostCapability.LEGACY_CONTRACTS, HostCapability.DIRECTORY, HostCapability.DEX,
                HostCapability.HOME_BAR_RENDER, HostCapability.GAME_EMOJI_SEND) : Set.of());
    }
}
