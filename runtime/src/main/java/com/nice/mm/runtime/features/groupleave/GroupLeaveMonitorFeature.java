package com.nice.mm.runtime.features.groupleave;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.GroupLeaveMonitorSettings;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.groupleave.GroupLeaveMonitorRuntime;

/** Independent membership notices and auto-replies; the host generation owns all registrations. */
public final class GroupLeaveMonitorFeature {
    private GroupLeaveMonitorFeature() { }

    public static void install(FeatureContext feature, Application application) throws Exception {
        HostEnvironment.requireWorker();
        boolean active = feature.setting(GroupLeaveMonitorSettings.ENABLED)
                || feature.setting(GroupLeaveMonitorSettings.INVITE_DETAIL_ENABLE)
                || feature.setting(GroupLeaveMonitorSettings.REPLY_ENABLE);
        if (!active) throw new IllegalStateException("Group leave monitor has no enabled behavior");
        var host = HostEnvironment.capture(application);
        if (!"com.tencent.mm".equals(host.process()) || host.version() != 3180L)
            throw new IllegalStateException("Group leave monitor supports WeChat 3180 only");
        new GroupLeaveMonitorRuntime(feature, application);
    }
}
