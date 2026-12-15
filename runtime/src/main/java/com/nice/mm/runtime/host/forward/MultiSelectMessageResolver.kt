package com.nice.mm.runtime.host.forward

import com.nice.mm.core.host.HostReflection
import java.lang.reflect.Field

/** Each callback owns an already captured message list; never query the DB from the UI callback. */
internal class MultiSelectMessageResolver(host: ForwardHost) {
    private val modern = host.profile == com.nice.mm.core.host.HostProfile.V8080_3220
    private val clickType = host.targets.type(if (modern) "com.tencent.mm.ui.chatting.component.v5" else "com.tencent.mm.ui.chatting.component.n5")
    private val linkType = host.targets.type(if (modern) "com.tencent.mm.ui.chatting.component.t5" else "com.tencent.mm.ui.chatting.component.l5")
    private val componentType = host.targets.type(if (modern) "com.tencent.mm.ui.chatting.component.j5" else "com.tencent.mm.ui.chatting.component.b5")
    private val messageType = host.targets.type(if (modern) "com.tencent.mm.storage.f9" else "com.tencent.mm.storage.e9")
    private val selected: Field = HostReflection.findField(clickType, "d").apply { check(List::class.java.isAssignableFrom(type)) }
    private val link: Field = HostReflection.findField(clickType, "g").apply { check(type == linkType) }
    private val owner: Field = HostReflection.findField(linkType, "d").apply { check(type == componentType) }
    private val messageId: Field = HostReflection.findField(messageType, "field_msgId")

    /** The source belongs to n5's selected row, not the last resumed Activity. */
    internal data class ForwardSource(val message: Any?, val id: Long, val talker: String, val time: Long, val type: Int)

    private val forwardFields = lazy {
        listOf("field_talker", "field_createTime", "field_type").map { HostReflection.findField(messageType, it) }
    }

    fun warmForward() { forwardFields.value }

    fun captureForward(root: Any?): List<ForwardSource> {
        if (!clickType.isInstance(root)) return emptyList()
        val list = selected.get(root) as? List<*> ?: return emptyList()
        val (talker, time, type) = forwardFields.value
        return list.map { item ->
            if (item == null || !messageType.isInstance(item)) ForwardSource(null, 0, "", Long.MAX_VALUE, 0)
            else ForwardSource(item, idOf(item), talker.get(item) as? String ?: "",
                time.getLong(item), type.getInt(item))
        }
    }

    fun isCurrent(source: ForwardSource): Boolean {
        val item = source.message ?: return false
        return source.id > 0 && source.talker.isNotBlank() && idOf(item) == source.id &&
            forwardFields.value[0].get(item) == source.talker && forwardFields.value[2].getInt(item) == source.type
    }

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
