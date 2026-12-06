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
        var host = HostEnvironment.capture(application);
        if (!"com.tencent.mm".equals(host.process()) || host.version() != 3180L)
            throw new IllegalStateException("New group mute supports WeChat 3180 main process only");
        NewGroupMuteRuntime.install(context, host.loader());
    }
}
