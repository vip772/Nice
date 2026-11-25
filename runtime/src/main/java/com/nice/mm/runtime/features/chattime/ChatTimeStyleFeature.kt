package com.nice.mm.runtime.features.chattime
import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.chattime.ChatTimeStyleRuntime
object ChatTimeStyleFeature {
    @JvmStatic fun install(context: FeatureContext, application: Application) {
        ChatTimeStyleRuntime.install(context, application)
    }
}
