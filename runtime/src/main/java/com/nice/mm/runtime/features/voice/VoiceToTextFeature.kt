package com.nice.mm.runtime.features.voice

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostCapability
import com.nice.mm.runtime.host.voice.VoiceToTextRuntime

object VoiceToTextFeature {
    @JvmStatic fun install(context: FeatureContext, application: Application) {
        context.requireHostCapability(HostCapability.VOICE_TO_TEXT)
        context.requireHostCapability(HostCapability.DIRECTORY)
        VoiceToTextRuntime.install(context, application)
    }
}
