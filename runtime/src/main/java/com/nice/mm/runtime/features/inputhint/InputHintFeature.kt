package com.nice.mm.runtime.features.inputhint
import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.inputhint.InputHintRuntime
object InputHintFeature {
    @JvmStatic fun install(context: FeatureContext, application: Application) = InputHintRuntime.install(context, application)
}
