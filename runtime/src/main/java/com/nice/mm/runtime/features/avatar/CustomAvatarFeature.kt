package com.nice.mm.runtime.features.avatar

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.avatar.CustomAvatarRuntime

/** Independent default-off installer; metadata, configuration and quotas live in core. */
object CustomAvatarFeature {
    @JvmStatic
    fun install(context: FeatureContext, application: Application) = CustomAvatarRuntime.install(context, application)
}
