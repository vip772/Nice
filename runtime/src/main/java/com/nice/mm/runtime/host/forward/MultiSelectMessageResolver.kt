package com.nice.mm.runtime.host.forward

import com.nice.mm.core.host.HostReflection
import java.lang.reflect.Field

/** Exact 3180 n5.d is the already captured message list; never invoke b5.w0 (it queries the DB). */
internal class MultiSelectMessageResolver(host: ForwardHost) {
    private val clickType = host.targets.type("com.tencent.mm.ui.chatting.component.n5")
    private val linkType = host.targets.type("com.tencent.mm.ui.chatting.component.l5")
    private val componentType = host.targets.type("com.tencent.mm.ui.chatting.component.b5")
    private val messageType = host.targets.type("com.tencent.mm.storage.e9")
    private val selected: Field = HostReflection.findField(clickType, "d").apply { check(List::class.java.isAssignableFrom(type)) }
    private val link: Field = HostReflection.findField(clickType, "g").apply { check(type == linkType) }
    private val owner: Field = HostReflection.findField(linkType, "d").apply { check(type == componentType) }
    private val messageId: Field = HostReflection.findField(messageType, "field_msgId")

    fun resolve(root: Any?): List<Any> {
        if (!clickType.isInstance(root)) return emptyList()
        val list = selected.get(root) as? List<*> ?: return emptyList()
        if (list.isEmpty() || list.size > 256) return emptyList()
        val result = ArrayList<Any>(list.size)
        for (entry in list) {
            if (entry == null || !messageType.isInstance(entry) ||
                idOf(entry) <= 0L) return emptyList()
            result.add(entry)
        }
        return result
    }

    fun idOf(message: Any): Long = (messageId.get(message) as? Number)?.toLong() ?: 0L

    fun component(root: Any?, type: Class<*>): Any? {
        if (type != componentType || !clickType.isInstance(root)) return null
        val parent = link.get(root) ?: return null
        return owner.get(parent)?.takeIf(type::isInstance)
    }
}
