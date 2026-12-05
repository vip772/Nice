package com.nice.mm.runtime.host.nicknamewidth

import android.widget.TextView
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Exact 8.0.78/3180 source contract; no title/visibility or database dependencies. */
internal class GroupNicknameWidthContract(private val loader: ClassLoader) {
    private fun type(name: String) = Class.forName(name, false, loader)
    private val holder = type("com.tencent.mm.ui.chatting.viewitems.h0")
    private val chat = type("gk5.d")
    private val message = type("com.tencent.mm.storage.e9")
    val binder: Method = type("com.tencent.mm.ui.chatting.viewitems.b0")
        .getDeclaredMethod("p", holder, chat, message, String::class.java).also {
            require(!Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE)
            it.isAccessible = true
        }
    private val userText = holder.getDeclaredField("userTV").also {
        require(!Modifier.isStatic(it.modifiers) && it.type == TextView::class.java)
        it.isAccessible = true
    }
    private val talker = chat.getDeclaredMethod("x").also {
        require(!Modifier.isStatic(it.modifiers) && it.returnType == String::class.java)
        it.isAccessible = true
    }

    fun view(value: Any?): TextView? =
        if (holder.isInstance(value)) userText.get(value) as? TextView else null

    fun room(value: Any?): String? =
        if (chat.isInstance(value)) (talker.invoke(value) as? String).orEmpty() else null
}
