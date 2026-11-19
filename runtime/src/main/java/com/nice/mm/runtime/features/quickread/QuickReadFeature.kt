package com.nice.mm.runtime.features.quickread

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.quickread.QuickReadInstaller

object QuickReadFeature {
    @JvmStatic
    fun install(feature: FeatureContext, application: Application) {
        QuickReadInstaller.install(feature, application)
    }
}
