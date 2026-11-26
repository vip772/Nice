package com.nice.mm.runtime.host.message

import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException

/** Infrastructure limits; no process-wide caches or retained host pages. */
internal class MessageWeakMap<K, V> : WeakHashMap<K, V>() {
    override fun put(key: K, value: V): V? {
        if (!containsKey(key) && size >= 256) throw RejectedExecutionException("Message view capacity")
        return super.put(key, value)
    }
}
internal class MessageConcurrentMap<K : Any, V : Any> : ConcurrentHashMap<K, V>() {
    override fun put(key: K, value: V): V? {
        if (!containsKey(key) && size >= 256) throw RejectedExecutionException("Message reflection capacity")
        return super.put(key, value)
    }
    override fun putIfAbsent(key: K, value: V): V? {
        if (!containsKey(key) && size >= 256) throw RejectedExecutionException("Message reflection capacity")
        return super.putIfAbsent(key, value)
    }
    /** Optional reflection memoization may be skipped at capacity; callers still use the resolved value. */
    fun putIfAbsentIfAvailable(key: K, value: V): V? = synchronized(this) {
        val existing = super.get(key)
        if (existing != null || size >= 256) return@synchronized existing
        super.putIfAbsent(key, value)
    }
}
internal fun <T : Any> messageConcurrentSet(): MutableSet<T> =
    java.util.Collections.newSetFromMap(MessageConcurrentMap<T, Boolean>())
