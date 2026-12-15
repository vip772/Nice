package com.nice.mm.runtime.host.redpacketdetails

import android.view.View
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.RejectedExecutionException

/** Bounded, generation-local reflection. Keeps the source's subclass-first/first-match traversal. */
internal class RedPacketDetailsMetadata {
    private class Entry(val fields: List<Field>, val getters: List<Method>, val setters: List<Method>, val namedRoot: Field?, val fallbackRoot: Field?)
    private val entries = HashMap<Class<*>, Entry>()
    private var fieldCount = 0
    private var methodCount = 0
    @Synchronized private fun entry(type: Class<*>): Entry {
        entries[type]?.let { return it }
        check(entries.size < 16) { "Red packet metadata capacity exceeded" }
        val fields = ArrayList<Field>()
        val methods = ArrayList<Method>()
        var current: Class<*>? = type
        while (current != null && current != Any::class.java) {
            fields.addAll(current.declaredFields)
            methods.addAll(current.declaredMethods)
            if (fields.size > 256 || methods.size > 128) throw RejectedExecutionException("Red packet metadata member capacity")
            current = current.superclass
        }
        fields.forEach { runCatching { it.isAccessible = true } }
        val getters = methods.filter { it.parameterTypes.contentEquals(arrayOf(Integer.TYPE)) && View::class.java.isAssignableFrom(it.returnType) }
        val setters = methods.filter { it.parameterTypes.let { p -> p.size == 2 && p[0] == Integer.TYPE && p[1].isAssignableFrom(String::class.java) } }
        (getters + setters).forEach { runCatching { it.isAccessible = true } }
        // Preserve the source's first named field and first fallback field, including null.
        // Counts include inherited copies, not just distinct declaring classes.
        val retainedMethods = getters.size + setters.size
        if (fieldCount + fields.size > 512 || methodCount + retainedMethods > 256)
            throw RejectedExecutionException("Red packet metadata aggregate capacity")
        val named = fields.firstOrNull { it.name == "itemView" }
        val fallback = fields.firstOrNull { it.name == "itemView" || it.type == View::class.java }
        return Entry(fields, getters, setters, named, fallback).also {
            entries[type] = it
            fieldCount += fields.size
            methodCount += retainedMethods
        }
    }
    fun warm(loader: ClassLoader, current: Boolean = false) {
        for (name in listOf(if (current) "qw5.s0" else "vv5.s0", "com.tencent.mm.plugin.luckymoney.ui.p3", "com.tencent.mm.plugin.luckymoney.model.j5")) {
            try { entry(Class.forName(name, false, loader)) } catch (_: ClassNotFoundException) { /* DEX fallback may use another declaration. */ }
        }
    }
    fun root(holder: Any): View? {
        val metadata = entry(holder.javaClass)
        return metadata.namedRoot?.let { read(it, holder) as? View }
            ?: metadata.fallbackRoot?.let { read(it, holder) as? View }
    }
    fun view(holder: Any, id: Int): android.widget.TextView? {
        if (id == 0) return null
        return entry(holder.javaClass).getters.firstNotNullOfOrNull { runCatching { it.invoke(holder, id) as? android.widget.TextView }.getOrNull() }
    }
    fun set(holder: Any, id: Int, text: String): Boolean {
        if (id == 0) return false
        var applied = false
        for (method in entry(holder.javaClass).setters) {
            if (runCatching { method.invoke(holder, id, text); true }.getOrDefault(false)) applied = true
        }
        return applied
    }
    fun timestamp(record: Any?): Long? {
        val visited = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
        fun find(value: Any?, depth: Int): Long? {
            if (value == null || depth > 4 || !visited.add(value)) return null
            if (visited.size > 256) throw RejectedExecutionException("Red packet record traversal capacity")
            when (value) { is String -> return RedPacketDetailsLogic.string(value); is Number -> return RedPacketDetailsLogic.number(value) }
            val type = value.javaClass
            if (type.isPrimitive || type.isArray || type.name.startsWith("android.") || type.name.startsWith("java.") || type.name.startsWith("kotlin.")) return null
            for (field in entry(type).fields) {
                val next = read(field, value) ?: continue
                // Primitive/string fields at depth 4 are accepted by the original implementation too.
                val result = when (next) { is String -> RedPacketDetailsLogic.string(next); is Number -> RedPacketDetailsLogic.number(next); else -> find(next, depth + 1) }
                if (result != null) return result
            }
            return null
        }
        return find(record, 0)
    }
    private fun read(field: Field, owner: Any) = runCatching { field.get(owner) }.getOrNull()
    @Synchronized fun clear() { entries.clear(); fieldCount = 0; methodCount = 0 }
}
