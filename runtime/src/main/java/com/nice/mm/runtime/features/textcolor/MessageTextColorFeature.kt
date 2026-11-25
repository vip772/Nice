package com.nice.mm.runtime.features.textcolor

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.textcolor.MessageTextColorRuntime

/** Independent enable generation; Nice owns hook installation and all retained resources. */
object MessageTextColorFeature {
    @JvmStatic fun install(context: FeatureContext, application: Application) {
        MessageTextColorRuntime.install(context, application)
    }
}
