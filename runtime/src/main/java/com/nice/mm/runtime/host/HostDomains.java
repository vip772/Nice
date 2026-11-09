package com.nice.mm.runtime.host;
import com.nice.mm.core.host.CapabilityKey;
import com.nice.mm.core.host.DexLocator;
/** Only implemented, real adapters have public keys. New domains require a reviewed adapter. */
public final class HostDomains {
    private HostDomains() { }
    public static final CapabilityKey<HostDirectory> DIRECTORY =
            new CapabilityKey<>("host.directory.v1", HostDirectory.class);
    public static final CapabilityKey<DexLocator> DEX = new CapabilityKey<>("host.dex.v1", DexLocator.class);
}
