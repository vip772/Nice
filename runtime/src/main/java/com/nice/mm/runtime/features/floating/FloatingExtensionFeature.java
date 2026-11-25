package com.nice.mm.runtime.features.floating;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.floating.FloatingFooterInstaller;
import com.nice.mm.runtime.host.floating.FloatingHeaderInstaller;

/** Two independent feature sessions own their complete runtime generations. */
public final class FloatingExtensionFeature {
    private FloatingExtensionFeature() { }
    public static void installHeader(FeatureContext context, Application application) {
        FloatingHeaderInstaller.install(context, application);
    }
    public static void installFooter(FeatureContext context, Application application) {
        FloatingFooterInstaller.install(context, application);
    }
}
