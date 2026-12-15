package com.nice.mm.runtime.host.swipe

import android.view.MotionEvent
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.DexQuery
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.chat.ChatBindingContract
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Resolve one exact ABI on the installation worker before exposing a gesture. */
internal class SwipeTargets(private val context: FeatureContext, private val loader: ClassLoader) {
    val profile = context.requireHostCapability(HostCapability.SWIPE_QUOTE)
    val modern = when (profile) {
        HostProfile.V8078_3180 -> false
        HostProfile.V8080_3220 -> true
        else -> error("Unsupported swipe profile")
    }
    val chat = if (modern) ChatBindingContract(loader) else null
    val message = chat?.message ?: type("com.tencent.mm.storage.e9")
    private var dex: com.nice.mm.core.host.CapabilityLease<com.nice.mm.core.host.DexLocator>? = null
    fun type(name: String): Class<*> = Class.forName(name, false, loader)
    fun method(owner: String, name: String, result: Class<*>, vararg args: Class<*>): Method =
        HostReflection.findMethod(type(owner), name, *args).apply {
            check(returnType == result && !Modifier.isAbstract(modifiers) && !Modifier.isStatic(modifiers))
        }
    fun locate(id: String, anchors: List<String>, owner: String, result: String, args: List<String>): Method {
        val lease = dex ?: context.capability(HostDomains.DEX).also { dex = it }
        return lease.get().locate(DexQuery("swipe_quote.$id", 1, anchors, owner, result, args, 0), null)
    }
    val adapterBind: Method = chat?.full ?: runCatching {
        method("com.tencent.mm.ui.chatting.adapter.k", "E0", Void.TYPE, type("vv5.s0"), Integer.TYPE)
    }.getOrElse {
        locate("adapter_bind", listOf("MicroMsg.ChattingDataAdapterV3", "_onBindViewHolder[", "msgInfo"),
            "com.tencent.mm.ui.chatting.adapter.k", "void", listOf("vv5.s0", "int"))
    }
    val touchMethods: List<Method> = listOf("onInterceptTouchEvent", "onTouchEvent").map {
        method("androidx.recyclerview.widget.RecyclerView", it, java.lang.Boolean.TYPE, MotionEvent::class.java)
    }
    val footerAttached = method(FOOTER, "onAttachedToWindow", Void.TYPE)
    val footerDetached = method(FOOTER, "onDetachedFromWindow", Void.TYPE)
    val quoteMethod: Method = if (modern) {
        method(FOOTER, "I1", Void.TYPE, String::class.java, java.lang.Long.TYPE, type("ga5.i"))
    } else runCatching {
        method(FOOTER, "V1", Void.TYPE, String::class.java, java.lang.Long.TYPE, type("p95.i"))
    }.getOrElse {
        locate("quote_method", listOf("invalid quote msg id"), FOOTER, "void", listOf("java.lang.String", "long", "p95.i"))
    }
    val retransmitDone: Method = if (modern) {
        method(RETRANSMIT, "D7", Void.TYPE, String::class.java)
    } else runCatching {
        method(RETRANSMIT, "i7", Void.TYPE, String::class.java)
    }.getOrElse {
        locate("retransmit_done", listOf("sendResult", "SendMsgUsernames"), RETRANSMIT, "void", listOf("java.lang.String"))
    }
    val chatEnter = method(FRAGMENT, if (modern) "Z0" else "a1", Void.TYPE)
    val chatExit = method(FRAGMENT, if (modern) "b1" else "c1", Void.TYPE)
    companion object {
        const val FOOTER = "com.tencent.mm.pluginsdk.ui.chat.ChatFooter"
        const val RETRANSMIT = "com.tencent.mm.ui.transmit.MsgRetransmitUI"
        const val FRAGMENT = "com.tencent.mm.ui.chatting.ChattingUIFragment"
    }
}
