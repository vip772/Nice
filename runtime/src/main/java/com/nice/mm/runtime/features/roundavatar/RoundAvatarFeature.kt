package com.nice.mm.runtime.features.roundavatar
import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.roundavatar.RoundAvatarRuntime
/** Independent Nice installer; platform resources remain in the reviewed host adapter. */
object RoundAvatarFeature {
    @JvmStatic fun install(context: FeatureContext, application: Application) = RoundAvatarRuntime.install(context, application)
}
