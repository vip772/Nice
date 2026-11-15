package com.nice.mm.runtime.features.terminate;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.terminate.QuickTerminateMenu;

/** Feature entry; host reflection and main-thread cleanup live in the owned menu adapter. */
public final class QuickTerminateFeature {
    private QuickTerminateFeature() { }
    public static void install(FeatureContext context, Application application) throws Exception {
        HostEnvironment.requireWorker();
        QuickTerminateMenu.install(context, application);
    }
}
