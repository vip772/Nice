package com.nice.mm.runtime.features.snscard;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.snscard.SnsCardRuntime;

/** Independent, default-off Moments appearance owner. */
public final class SnsCardFeature {
    public static void install(FeatureContext context, Application application) throws Exception {
        SnsCardRuntime.install(context, application);
    }

    private SnsCardFeature() { }
}
