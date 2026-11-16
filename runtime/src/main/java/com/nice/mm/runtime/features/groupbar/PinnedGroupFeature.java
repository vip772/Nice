package com.nice.mm.runtime.features.groupbar;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.groupbar.GroupBarServices;

/** Independent native homepage group bar; platform ownership is contained in its reviewed adapter. */
public final class PinnedGroupFeature {
    private PinnedGroupFeature() { }

    public static void install(FeatureContext context, Application application) {
        GroupBarServices.install(context, application);
    }
}
