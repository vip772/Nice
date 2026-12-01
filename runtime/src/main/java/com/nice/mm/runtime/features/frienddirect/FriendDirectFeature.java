package com.nice.mm.runtime.features.frienddirect;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.frienddirect.FriendDirectInstaller;

/** Independent default-off owner; statistics is only its optional visible click carrier. */
public final class FriendDirectFeature {
    private FriendDirectFeature() { }
    public static void install(FeatureContext context, Application application) throws Exception {
        FriendDirectInstaller.install(context, application);
    }
}
