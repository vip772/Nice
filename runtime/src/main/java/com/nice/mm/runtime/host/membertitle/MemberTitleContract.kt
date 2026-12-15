package com.nice.mm.runtime.host.membertitle

import android.widget.TextView
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.membertitle.MemberTitleModel
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Resolve one reviewed nickname/visibility pair, never a fallback across builds. */
internal class MemberTitleContract(private val loader: ClassLoader, profile: HostProfile) {
    private val modern = when (profile) {
        HostProfile.V8078_3180 -> false
        HostProfile.V8080_3220 -> true
        else -> error("Unsupported member title host profile")
    }
    private fun type(name: String) = Class.forName(name, false, loader)
    private val holder = type("com.tencent.mm.ui.chatting.viewitems.h0")
    private val chat = type(if (modern) "wk5.d" else "gk5.d")
    private val message = type(if (modern) "com.tencent.mm.storage.f9" else "com.tencent.mm.storage.e9")
    private val component = type(if (modern) "com.tencent.mm.ui.chatting.component.v2" else "com.tencent.mm.ui.chatting.component.q2")
    val binder: Method = type("com.tencent.mm.ui.chatting.viewitems.b0")
        .getDeclaredMethod("p", holder, chat, message, String::class.java).also {
            require(!Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers) && it.returnType == Void.TYPE)
            it.isAccessible = true
        }
    val refresh: Method = component.getDeclaredMethod("w0").also {
        require(!Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers) && it.returnType == Void.TYPE)
        it.isAccessible = true
    }
    private val userText = HostReflection.findField(holder, "userTV").also {
        require(!Modifier.isStatic(it.modifiers) && it.type == TextView::class.java)
    }
    private val nativeVisible = HostReflection.findField(component, "e").also {
        require(!Modifier.isStatic(it.modifiers) && it.type == Boolean::class.javaPrimitiveType)
    }
    private val componentGetter = HostReflection.findMethod(chat, "a", Class::class.java).also {
        require(!Modifier.isStatic(it.modifiers) && it.returnType != Void.TYPE)
        if (modern) require(it.returnType == type("ho.e"))
    }
    private val componentTypes = component.interfaces.filter {
        (!modern || it.name == "qk5.o") && componentGetter.returnType.isAssignableFrom(it)
    }.also { require(it.isNotEmpty()) }
    private val talker = HostReflection.findMethod(chat, "x").also {
        require(!Modifier.isStatic(it.modifiers) && it.returnType == String::class.java)
    }
    private val outgoing = HostReflection.findField(message, "field_isSend").also {
        require(!Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType)
    }

    fun view(value: Any?): TextView? = if (holder.isInstance(value)) userText.get(value) as? TextView else null
    fun room(value: Any?): String = if (chat.isInstance(value)) (HostReflection.invoke(talker, value) as? String).orEmpty() else ""
    fun isOutgoing(value: Any?): Boolean = !message.isInstance(value) || outgoing.getInt(value) == 1
    fun component(value: Any?): Any? {
        if (!chat.isInstance(value)) return null
        for (api in componentTypes) {
            val candidate = HostReflection.invoke(componentGetter, value, api)
            if (component.isInstance(candidate)) return candidate
        }
        return null
    }
    fun allows(value: Any?): Boolean = component.isInstance(value) && nativeVisible.getBoolean(value)
    fun isRoom(value: Any?, room: String): Boolean = MemberTitleModel.isRoomId(room) && room(value) == room
}
