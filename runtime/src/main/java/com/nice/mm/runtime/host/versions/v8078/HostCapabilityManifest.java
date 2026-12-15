package com.nice.mm.runtime.host.versions.v8078;

import com.nice.mm.core.feature.FeatureEnvironment;
import com.nice.mm.core.host.HostProfile;

/** Source-backed contracts for the registered APK. Installers still validate each used member.
 * LEGACY_CONTRACTS marks existing adapters awaiting incremental extraction, not a generic ABI.
 * These are compatibility declarations, distinct from HostCapabilities' owned service leases. */
public final class HostCapabilityManifest {
    private HostCapabilityManifest() { }
    public static FeatureEnvironment environment(HostProfile profile) {
        return com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(profile);
    }
}
