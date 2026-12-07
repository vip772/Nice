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
        var host = HostEnvironment.capture(application);
        if (!"com.tencent.mm".equals(host.process()) || host.version() != 3180L)
            throw new IllegalStateException("Red packet details supports WeChat 3180 main process only");
        RedPacketDetailsRuntime.install(context, application, host.loader());
    }
}
