package com.nice.mm.runtime.features.realtail

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.realtail.GroupRealNameTailServices

/** Independent group-chat owner for the native real-name tail. */
object GroupRealNameTailFeature {
    @JvmStatic
    fun install(context: FeatureContext, application: Application) =
        GroupRealNameTailServices.install(context, application)
}
