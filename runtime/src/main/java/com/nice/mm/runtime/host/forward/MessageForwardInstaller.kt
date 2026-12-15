package com.nice.mm.runtime.host.forward

import android.app.Activity
import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.MessageForwardSettings as S
import com.nice.mm.runtime.host.HostEnvironment

object MessageForwardInstaller {
    @JvmStatic fun install(context: FeatureContext, application: Application) {
        HostEnvironment.requireWorker()
        val profile = context.requireHostCapability(com.nice.mm.core.host.HostCapability.MESSAGE_FORWARD)
        context.requireHostCapability(com.nice.mm.core.host.HostCapability.DIRECTORY)
        // Account-not-ready must reach the registry before opening the disk owner, whose close is asynchronous.
        val massSendStorage = OfficialMassSendSender.loadStorage(ForwardTargets(context, application.classLoader), profile)
        val host = ForwardHost(context, application)
        context.own(host)
        context.own(host.ui)
        val report: (String, Throwable?) -> Unit = { _, failure -> if (failure != null) context.report(failure) }
        val resolver = SnsForwardContentResolver(host, report)
        context.own(resolver)
        context.own(AutoCloseable { host.coordinator.close() })
        host.coordinator.install(massSendStorage)
        val runtime = MessageForwardHooker(host, resolver, report)
        context.own(AutoCloseable { runtime.destroy() })
        val callback = if (profile == com.nice.mm.core.host.HostProfile.V8080_3220) "D7" else "i7"
        val done = host.targets.exact("Lcom/tencent/mm/ui/transmit/MsgRetransmitUI;->$callback(Ljava/lang/String;)V")
        context.modify(done) { call ->
            val activity = call.receiver() as? Activity
            if (activity != null && host.coordinator.retransmitDone(activity)) null else call.proceed()
        }
        runtime.install()
        if (context.setting(S.SNS_ENABLED)) {
            val menus = SnsForwardMenus(host, resolver, runtime)
            context.own(menus)
            menus.install()
        }
    }
}
