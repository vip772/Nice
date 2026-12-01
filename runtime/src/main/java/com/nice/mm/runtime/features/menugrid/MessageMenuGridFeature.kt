package com.nice.mm.runtime.features.menugrid

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.menugrid.MessageMenuGridRuntime

object MessageMenuGridFeature {
    @JvmStatic fun install(context: FeatureContext, application: Application) {
        MessageMenuGridRuntime.install(context, application)
    }
}
