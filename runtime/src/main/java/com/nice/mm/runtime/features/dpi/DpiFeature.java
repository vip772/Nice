package com.nice.mm.runtime.features.dpi;
import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.dpi.DpiRuntime;
public final class DpiFeature {
    private DpiFeature() { }
    public static void install(FeatureContext context, Application application) throws Exception {
        HostEnvironment.requireWorker();
        DpiRuntime.install(context, application, true);
    }
    public static void installChild(FeatureContext context, Application application) throws Exception {
        HostEnvironment.requireWorker();
        DpiRuntime.install(context, application, false);
    }
}
