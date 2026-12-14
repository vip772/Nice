package com.nice.mm.runtime.features.groupmute;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.groupmute.NewGroupMuteRuntime;

/** Independent installer; all native access remains generation-owned. */
public final class NewGroupMuteFeature {
    private NewGroupMuteFeature() { }

    public static void install(FeatureContext context, Application application) throws Exception {
        HostEnvironment.requireWorker();
        context.requireHostCapability(com.nice.mm.core.host.HostCapability.LEGACY_CONTRACTS);
        NewGroupMuteRuntime.install(context, application.getClassLoader());
    }
}
