package com.nice.mm.runtime.host;
import com.nice.mm.core.host.DexLocator;
import com.nice.mm.core.host.HostIdentity;
public final class HostLocators {
    private HostLocators() { }
    public static HostDirectory directory(HostIdentity identity) throws Exception {
        if (identity.version() != 3180L || !identity.process().equals("com.tencent.mm"))
            throw new UnsupportedOperationException("Directory version unsupported");
        return new HostDirectory(identity.loader());
    }
    public static DexLocator open(HostIdentity identity) {
        HostEnvironment.requireWorker();
        return new DexLocator(identity, ColdStartDexIndex.select(identity, DexKitBackend::new),
                HostEnvironment::requireWorker, 128);
    }
}
