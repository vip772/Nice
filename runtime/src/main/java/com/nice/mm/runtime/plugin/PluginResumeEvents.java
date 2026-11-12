package com.nice.mm.runtime.plugin;

import com.nice.mm.core.feature.FeatureContext;

/** Hooks are leased through FeatureContext; the adapter exposes detached activity names only. */
public final class PluginResumeEvents {
    private PluginResumeEvents() {}

    public static void attach(FeatureContext feature, HostPluginRuntime runtime) throws Exception {
        feature.after(
                android.app.Activity.class.getDeclaredMethod("onResume"),
                call -> {
                    if (call.receiver() instanceof android.app.Activity activity) {
                        runtime.resumed(activity);
                        if(runtime.hasRunning()) runtime.event("onHostResume",
                                java.util.Map.of("activity", activity.getClass().getName()));
                    }
                });
    }
}
