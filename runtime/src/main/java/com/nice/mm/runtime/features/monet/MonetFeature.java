package com.nice.mm.runtime.features.monet;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.monet.MonetServices;

/** Independent native API102 installation with generation-owned UI resources. */
public final class MonetFeature {
    private MonetFeature() { }

    public static void install(FeatureContext context, Application application) throws Exception {
        MonetServices.install(context, application);
    }
}
