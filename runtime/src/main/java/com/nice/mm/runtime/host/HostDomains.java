package com.nice.mm.runtime.host;
import com.nice.mm.core.host.CapabilityKey;
import com.nice.mm.core.host.DexLocator;
/** Only implemented, real adapters have public keys. New domains require a reviewed adapter. */
public final class HostDomains {
    private HostDomains() { }
    public static final CapabilityKey<HostDirectory> DIRECTORY =
            new CapabilityKey<>("host.directory.v1", HostDirectory.class);
    public static final CapabilityKey<DexLocator> DEX = new CapabilityKey<>("host.dex.v1", DexLocator.class);
    public static final CapabilityKey<com.nice.mm.runtime.host.homebar.HomeBarRenderResources> HOME_BAR_RENDER =
            new CapabilityKey<>("host.home_bar_render.v1", com.nice.mm.runtime.host.homebar.HomeBarRenderResources.class);
}
