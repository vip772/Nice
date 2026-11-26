package com.nice.mm.runtime.features.floating;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.homebar.HomeBarOwner;

/** Independent home navigation owner; no dependency on the other floating feature switches. */
public final class FloatingHomeBarFeature {
    private FloatingHomeBarFeature() { }
    public static void install(FeatureContext context, Application application) {
        HomeBarOwner.install(context, application);
    }
}
