package com.nice.mm.runtime.features.bubble
import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.bubble.MessageBubbleRuntime
/** One independently enabled/owned item-binding renderer; native libxposed through FeatureContext. */
object MessageBubbleFeature {
    @JvmStatic fun install(context: FeatureContext, application: Application) {
        MessageBubbleRuntime.install(context, application)
    }
}