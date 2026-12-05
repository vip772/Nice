package com.nice.mm.runtime.features.chattoolbar

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.chattoolbar.ChatToolbarRuntime

/** Business registration binds the independent toolbar generation through FeatureContext. */
object ChatToolbarFeature {
    @JvmStatic fun install(context: FeatureContext, application: Application) =
        ChatToolbarRuntime.install(context, application)
}
