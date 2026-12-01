package com.nice.mm.runtime.features.entryvisibility;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.entryvisibility.EntryVisibilityRuntime;

/** Independent default-off Nice installer; native resources belong to the host adapter. */
public final class MeEntryVisibilityFeature {
    private MeEntryVisibilityFeature() { }
    public static void install(FeatureContext feature, Application application) throws Exception {
        EntryVisibilityRuntime.install(feature, application);
    }
}
