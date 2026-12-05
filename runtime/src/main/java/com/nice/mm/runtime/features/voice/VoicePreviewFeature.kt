package com.nice.mm.runtime.features.voice

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.voice.VoicePreviewRuntime

object VoicePreviewFeature {
    @JvmStatic fun install(context: FeatureContext, application: Application) = VoicePreviewRuntime.install(context, application)
}
