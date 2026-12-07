package com.nice.mm.runtime.features.homecapsule;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.homecapsule.HomeCapsuleRuntime;

/** Independently owned, default-off homepage appearance generation. */
public final class HomeCapsuleFeature {
    public static void install(FeatureContext context, Application application) throws Exception {
        HomeCapsuleRuntime.install(context, application);
    }

    private HomeCapsuleFeature() { }
}
