package com.nice.mm.runtime.host.floating

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.HostEnvironment

object FloatingFooterInstaller {
    @JvmStatic fun install(context: FeatureContext, application: Application) {
        HostEnvironment.requireWorker()
        val owner = FloatingChatFooter(context)
        context.own(owner)
        owner.install(application)
    }
}
