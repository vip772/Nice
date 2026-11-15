package com.nice.mm.runtime.features.home;
import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.home.HomeServices;
/** One independently owned homepage enable generation. */
public final class HomeExtensionFeature {
    private HomeExtensionFeature() { }
    public static void install(FeatureContext context, Application application) throws Exception {
        HomeServices.install(context, application);
    }
}
