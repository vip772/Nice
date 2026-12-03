package com.nice.mm.runtime.features.terminate;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.terminate.QuickTerminateMenu;

/** Independent settings shortcut; no dependency on the termination switch. */
public final class QuickSettingsFeature {
    private QuickSettingsFeature() { }

    public static void install(FeatureContext context, Application application) throws Exception {
        HostEnvironment.requireWorker();
        QuickTerminateMenu.installSettings(context, application);
    }
}
