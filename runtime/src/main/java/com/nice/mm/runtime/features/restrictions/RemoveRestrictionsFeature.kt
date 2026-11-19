package com.nice.mm.runtime.features.restrictions

import android.app.Activity
import android.content.Intent
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.RemoveRestrictionsSettings
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.host.MethodDescriptor
import com.nice.mm.runtime.host.HostEnvironment
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** The three pl paths use the verified declarations for WeChat 8.0.78 (3180). */
object RemoveRestrictionsFeature {
    @JvmStatic
    fun install(feature: FeatureContext, loader: ClassLoader) {
        HostEnvironment.requireWorker()
        val active = { feature.isActive }
        if (feature.setting(RemoveRestrictionsSettings.TYPING)) {
            val send = target(loader, "Lcom/tencent/mm/ui/chatting/component/cn;->u0(I)V")
            feature.modify(send) { if (active()) null else it.proceed() }
        }
        if (feature.setting(RemoveRestrictionsSettings.CALL_MEDIA))
            CallMedia(feature, loader, active).install()
        if (feature.setting(RemoveRestrictionsSettings.FORWARD))
            installForward(feature, loader, active)
    }

    private fun installForward(
        feature: FeatureContext,
        loader: ClassLoader,
        active: () -> Boolean,
    ) {
        val limit = target(loader, "Lcom/tencent/mm/ui/transmit/SelectConversationUI;->s8(Z)Z")
        val contactPage =
            target(
                loader,
                "Lcom/tencent/mm/ui/mvvm/MvvmContactListUI;->onCreate(Landroid/os/Bundle;)V",
            )
        val configuration = target(loader, "Lsr5/d5;->F7()Lof5/a;")
        val componentIntent = target(loader, "Lao5/o;->getIntent()Landroid/content/Intent;")
        feature.modify(limit) { if (active()) false else it.proceed() }
        feature.modify(contactPage) { call ->
            if (active()) (call.receiver() as? Activity)?.intent?.let(::rewriteForwardLimit)
            call.proceed()
        }
        feature.modify(configuration) { call ->
            if (active())
                (HostReflection.invoke(componentIntent, call.receiver()) as? Intent)?.let(
                    ::rewriteForwardLimit
                )
            call.proceed()
        }
    }

    internal fun rewriteForwardLimit(intent: Intent) {
        if (intent.getIntExtra("max_limit_num", -1) != 9) return
        val forward =
            intent.getIntExtra("list_type", -1) == 14 ||
                intent.getBooleanExtra("ForwardParams_ForwardByUIC", false) ||
                intent.hasExtra("Retr_Msg_Id") ||
                intent.hasExtra("Retr_Msg_view_model")
        if (!forward) return
        intent.putExtra("max_limit_num", Int.MAX_VALUE)
        intent.removeExtra("too_many_member_tip_string")
    }
}

private class CallMedia(
    private val feature: FeatureContext,
    loader: ClassLoader,
    private val active: () -> Boolean,
) {
    private val occupied =
        listOf(
                "C(Landroid/content/Context;)Z",
                "D(Landroid/content/Context;Landroid/content/DialogInterface\$OnClickListener;)Z",
                "e(Landroid/content/Context;)Z",
                "f(Landroid/content/Context;Landroid/content/DialogInterface\$OnClickListener;)Z",
                "h(Landroid/content/Context;ZLandroid/content/DialogInterface\$OnClickListener;)Z",
                "i(Landroid/content/Context;ZLandroid/os/Bundle;)Z",
                "v(Landroid/content/Context;)Z",
                "w(Landroid/content/Context;Landroid/content/DialogInterface\$OnClickListener;)Z",
                "H()Z",
            )
            .map { target(loader, "Lpq/b;->$it", static = true) }
    private val guard =
        target(
            loader,
            "Lcom/tencent/mm/ui/chatting/viewitems/nq;->g(Lgk5/d;Lcom/tencent/mm/storage/e9;Lcom/tencent/mm/plugin/msgquote/model/MsgQuoteItem;)Z",
            static = true,
        )
    private val dispatch =
        HostReflection.findMethod(
                Class.forName("com.tencent.mm.sdk.event.IEvent", false, loader),
                "e",
            )
            .apply { check(returnType == Boolean::class.javaPrimitiveType) }
    private val event =
        Class.forName("com.tencent.mm.autogen.events.VoipCheckIsDeviceUsingEvent", false, loader)
    private val result = HostReflection.findField(event, "g").apply { check(type.name == "fm.g10") }
    private val flags =
        listOf("a", "b", "c").map { name ->
            HostReflection.findField(result.type, name).apply {
                check(type == Boolean::class.javaPrimitiveType && !Modifier.isStatic(modifiers))
            }
        }
    private val depth = ThreadLocal<Int>()

    fun install() {
        occupied.forEach { method ->
            feature.modify(method) { if (active()) false else it.proceed() }
        }
        feature.after(dispatch) { call ->
            val receiver = call.receiver()
            if (active() && (depth.get() ?: 0) > 0 && event.isInstance(receiver)) {
                result.get(receiver)?.let { value -> flags.forEach { it.setBoolean(value, false) } }
            }
        }
        feature.modify(guard) { call ->
            if (!active()) return@modify call.proceed()
            val previous = depth.get()
            depth.set((previous ?: 0) + 1)
            try {
                call.proceed()
            } finally {
                if (previous == null) depth.remove() else depth.set(previous)
            }
        }
    }
}

private fun target(loader: ClassLoader, descriptor: String, static: Boolean = false): Method =
    MethodDescriptor.resolve(descriptor, loader).apply {
        check(!Modifier.isAbstract(modifiers) && Modifier.isStatic(modifiers) == static)
    }
