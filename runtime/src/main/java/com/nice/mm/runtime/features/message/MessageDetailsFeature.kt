package com.nice.mm.runtime.features.message

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostCapability
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.message.MessageDetailsRuntime
import com.nice.mm.runtime.host.message.MessageResources

object MessageDetailsFeature {
    @JvmStatic
    fun install(context: FeatureContext, application: Application) {
        HostEnvironment.requireWorker()
        context.requireHostCapability(HostCapability.MESSAGE_DETAILS)
        val resources = MessageResources(context)
        val runtime = MessageDetailsRuntime(context, application, resources) { _, failure ->
            if (failure != null) context.report(failure)
        }
        context.own(runtime)
        runtime.install()
    }
}
