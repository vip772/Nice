package com.nice.mm.runtime.features.grouphistory;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.grouphistory.GroupMemberHistoryRuntime;

/** Native API102 installer; every resource belongs to this feature generation. */
public final class GroupMemberHistoryFeature {
    private GroupMemberHistoryFeature() { }
    public static void install(FeatureContext feature, Application application) throws Exception {
        GroupMemberHistoryRuntime.install(feature, application);
    }
}
