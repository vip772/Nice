package com.nice.mm.runtime.features.media;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.media.AutoMergeRuntime;

public final class AutoMergeFeature {
    private AutoMergeFeature() { }
    public static void install(FeatureContext context, Application application) throws Exception {
        HostEnvironment.requireWorker();
        AutoMergeRuntime.install(context, application);
    }
}
