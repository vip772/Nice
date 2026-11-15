package com.nice.mm.runtime.features.home;

import android.app.Application;

import com.nice.mm.core.feature.FeatureContext;

/** Independently owned, native API102 feature installation. */
public final class HomeSidePanelFeature {
    private HomeSidePanelFeature() {}

    public static void install(FeatureContext context, Application application) throws Exception {
        com.nice.mm.runtime.host.sidepanel.PanelServices.install(context, application);
    }
}
