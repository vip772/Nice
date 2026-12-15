package com.nice.mm.runtime.features.inputhint
import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostCapability
import com.nice.mm.runtime.host.inputhint.InputHintRuntime
object InputHintFeature {
    @JvmStatic fun install(context: FeatureContext, application: Application) {
        context.requireHostCapability(HostCapability.INPUT_HINT)
        context.requireHostCapability(HostCapability.DIRECTORY)
        InputHintRuntime.install(context, application)
    }
}
