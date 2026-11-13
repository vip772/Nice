package com.nice.mm.runtime.features.media;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.media.AutoCacheRuntime;

public final class AutoCacheFeature {
    private AutoCacheFeature() { }
    public static void install(FeatureContext context, Application application) throws Exception {
        HostEnvironment.requireWorker();
        AutoCacheRuntime.install(context, application);
    }
}
