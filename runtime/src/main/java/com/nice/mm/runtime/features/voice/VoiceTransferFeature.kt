package com.nice.mm.runtime.features.voice

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.forward.VoiceTransferRuntime

object VoiceTransferFeature {
    @JvmStatic fun install(context: FeatureContext, application: Application) =
        VoiceTransferRuntime.install(context, application)
}
