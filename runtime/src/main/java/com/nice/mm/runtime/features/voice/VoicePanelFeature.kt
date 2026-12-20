package com.nice.mm.runtime.features.voice

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.voice.VoicePanelRuntime

object VoicePanelFeature {
    @JvmStatic fun install(context: FeatureContext, application: Application) = VoicePanelRuntime.install(context, application)
}
