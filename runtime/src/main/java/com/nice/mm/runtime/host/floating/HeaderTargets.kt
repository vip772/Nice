package com.nice.mm.runtime.host.floating

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostCapability
import com.nice.mm.runtime.host.HostEnvironment

/** Compatibility name; all resolution is performed by the single target implementation. */
internal typealias HeaderTargets = FloatingHeaderTargets

object FloatingHeaderInstaller {
    @JvmStatic fun install(context: FeatureContext, application: Application) {
        HostEnvironment.requireWorker()
        context.requireHostCapability(HostCapability.FLOATING_CHAT_HEADER)
        val targets = FloatingHeaderTargets(context, application.classLoader)
        val owner = FloatingChatHeader(context, application, targets)
        context.own(owner)
        try { owner.install() } catch (failure: Throwable) { owner.close(); throw failure }
    }
}
