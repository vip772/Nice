package com.nice.mm.runtime.features.floating;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.floating.FloatingGroupStatisticsInstaller;

/** Independent default-off statistics; no dependency on the floating title or composer switch. */
public final class FloatingGroupStatisticsFeature {
    private FloatingGroupStatisticsFeature() { }
    public static void install(FeatureContext context, Application application) {
        FloatingGroupStatisticsInstaller.install(context, application);
    }
}
