package com.nice.mm.runtime.features.redpacketdetails;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.redpacketdetails.RedPacketDetailsRuntime;

/** Nice generation, version and process boundary; independent of automatic claiming. */
public final class RedPacketDetailsFeature {
    private RedPacketDetailsFeature() { }
    public static void install(FeatureContext context, Application application) throws Exception {
        HostEnvironment.requireWorker();
        context.requireHostCapability(com.nice.mm.core.host.HostCapability.RED_PACKET_DETAILS);
        RedPacketDetailsRuntime.install(context, application, application.getClassLoader());
    }
}
