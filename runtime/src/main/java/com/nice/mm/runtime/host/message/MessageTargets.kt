package com.nice.mm.runtime.host.message

import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.DexQuery
import com.nice.mm.core.host.HostProfile
import com.nice.mm.runtime.host.chat.ChatBindingContract
import com.nice.mm.runtime.host.HostDomains
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Exact retained 3180 declarations; source anchors remain the bounded item/full fallback. */
internal class MessageTargets(private val context: FeatureContext, private val loader: ClassLoader) {
    private var dex: com.nice.mm.core.host.CapabilityLease<com.nice.mm.core.host.DexLocator>? = null
    private val current by lazy { ChatBindingContract(loader) }
    private val modern = context.hostProfile() == HostProfile.V8080_3220
    private fun type(name: String) = Class.forName(name, false, loader)
    fun adapter(): Class<*> = type("com.tencent.mm.ui.chatting.adapter.k")
    private fun method(owner: String, name: String, vararg args: Class<*>): Method =
        type(owner).getDeclaredMethod(name, *args).apply {
            check(returnType == Void.TYPE && !Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers))
            isAccessible = true
        }
    fun item(): Method = if (modern) current.item else runCatching {
        method("xl5.g", "h", type("vv5.s0"), type("vv5.c"), Integer.TYPE, Integer.TYPE, java.lang.Boolean.TYPE, List::class.java)
    }.getOrElse {
        locate("message_details.item", listOf("MicroMsg.MvvmChattingItem", "[onBindView]"), "xl5.g",
            listOf("vv5.s0", "vv5.c", "int", "int", "boolean", "java.util.List"))
    }
    fun full(): Method {
        if (modern) return current.full
        val holder = type("vv5.s0")
        return runCatching { method(adapter().name, "E0", holder, Integer.TYPE) }.getOrElse {
            locate("message_details.full", listOf("MicroMsg.ChattingDataAdapterV3", "_onBindViewHolder[", "msgInfo"),
                adapter().name, listOf(holder.name, "int"))
        }
    }
    fun binds(): List<Method> {
        if (modern) return listOf(current.full, current.payload)
        val holder = type("vv5.s0")
        val full = full()
        val payload = adapter().getMethod("F0", holder, Integer.TYPE, List::class.java).apply {
            check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
            isAccessible = true
        }
        return listOf(full, payload)
    }
    private fun locate(id: String, anchors: List<String>, owner: String, args: List<String>): Method {
        val lease = dex ?: context.capability(HostDomains.DEX).also { dex = it }
        return lease.get().locate(DexQuery(id, 1, anchors, owner, "void", args, 0), null)
    }
}
