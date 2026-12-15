package com.nice.mm.runtime.features.editmsg
import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostCapability
import com.nice.mm.runtime.host.editmsg.EditMessageRuntime
object EditMessageFeature {
    @JvmStatic fun install(context: FeatureContext, application: Application) {
        context.requireHostCapability(HostCapability.EDIT_MESSAGE)
        context.requireHostCapability(HostCapability.DIRECTORY)
        EditMessageRuntime.install(context, application)
    }
}
