package com.nice.mm.runtime.features.grouprename

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.grouprename.GroupRenameMonitorServices

object GroupRenameMonitorFeature {
    @JvmStatic
    fun install(context: FeatureContext, application: Application) =
        GroupRenameMonitorServices.install(context, application)
}
