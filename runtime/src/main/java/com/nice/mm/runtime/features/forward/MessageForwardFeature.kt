package com.nice.mm.runtime.features.forward
import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.forward.MessageForwardInstaller
object MessageForwardFeature {
    @JvmStatic fun install(context: FeatureContext, application: Application) {
        HostEnvironment.requireWorker()
        MessageForwardInstaller.install(context, application)
    }
}
