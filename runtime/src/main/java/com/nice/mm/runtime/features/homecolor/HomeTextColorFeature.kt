package com.nice.mm.runtime.features.homecolor
import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.homecolor.HomeTextColorRuntime
/** Independent default-off generation. Nice owns every hook and retained resource. */
object HomeTextColorFeature {
    @JvmStatic fun install(context: FeatureContext, application: Application) {
        HomeTextColorRuntime.install(context, application)
    }
}
