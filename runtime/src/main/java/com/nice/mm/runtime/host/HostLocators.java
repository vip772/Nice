package com.nice.mm.runtime.host;
import com.nice.mm.core.host.DexLocator;
import com.nice.mm.core.host.HostIdentity;
public final class HostLocators {
    private HostLocators() { }
    public static HostDirectory directory(HostIdentity identity) throws Exception {
        if (!identity.profile().recognized() || !identity.process().equals("com.tencent.mm"))
            throw new UnsupportedOperationException("Directory version unsupported");
        return new HostDirectory(identity.loader(), identity.profile());
    }
    public static DexLocator open(HostIdentity identity, Runnable requireCurrent) {
        HostEnvironment.requireWorker();
        if (!identity.profile().recognized()) throw new UnsupportedOperationException("DEX build unsupported");
        requireCurrent.run();
        return new DexLocator(identity, ColdStartDexIndex.select(identity, DexKitBackend::new),
                HostEnvironment::requireWorker, 128, requireCurrent);
    }
}
