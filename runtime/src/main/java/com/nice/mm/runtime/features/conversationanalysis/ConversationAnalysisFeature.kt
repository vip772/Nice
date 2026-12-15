package com.nice.mm.runtime.features.conversationanalysis

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostCapability
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.conversationanalysis.AnalysisHostApi
import com.nice.mm.runtime.host.conversationanalysis.ConversationAnalysisMenuRuntime

object ConversationAnalysisFeature {
    @JvmStatic
    fun install(context: FeatureContext, application: Application) {
        HostEnvironment.requireWorker()
        context.requireHostCapability(HostCapability.CONVERSATION_ANALYSIS)
        context.requireHostCapability(HostCapability.DIRECTORY)
        val directory = context.capability(HostDomains.DIRECTORY).get()
        val api = AnalysisHostApi(context, application, directory)
        val runtime = ConversationAnalysisMenuRuntime(context, application, api)
        context.own(runtime)
        runtime.install()
    }
}
