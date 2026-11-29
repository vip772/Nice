package com.nice.mm.runtime.features.customnotification;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.CustomNotificationSettings;
import com.nice.mm.runtime.host.customnotification.CustomNotificationRuntime;

/** Real notification installer; all platform resources are owned by its feature generation. */
public final class CustomNotificationFeature {
    private CustomNotificationFeature() { }

    public static void install(FeatureContext feature, Application application) throws Exception {
        com.nice.mm.runtime.host.HostEnvironment.requireWorker();
        if (!CustomNotificationSettings.ID.equals(feature.id()))
            throw new IllegalArgumentException("Custom notification feature identity mismatch");
        if (application == null || application.getClassLoader() == null)
            throw new IllegalStateException("Custom notification host loader unavailable");
        CustomNotificationRuntime.install(feature, application);
    }
}
