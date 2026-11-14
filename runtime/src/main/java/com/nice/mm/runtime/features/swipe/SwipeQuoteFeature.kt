package com.nice.mm.runtime.features.swipe

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.swipe.SwipeQuoteInstaller

object SwipeQuoteFeature {
    @JvmStatic
    fun install(context: FeatureContext, application: Application) {
        HostEnvironment.requireWorker()
        SwipeQuoteInstaller.install(context, application)
    }
}
