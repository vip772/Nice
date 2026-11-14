package com.nice.mm.runtime.host.swipe

import java.util.LinkedHashMap
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException

/** Per-generation metadata only. Saturation rejects an entry instead of retaining unbounded host data. */
internal class SwipeMemberMap<K : Any, V : Any>(private val capacity: Int = 128) : ConcurrentHashMap<K, V>() {
    @Synchronized override fun put(key: K, value: V): V? {
        if (!containsKey(key) && size >= capacity) throw RejectedExecutionException("Swipe member capacity")
        return super.put(key, value)
    }
    @Synchronized override fun putIfAbsent(key: K, value: V): V? {
        if (!containsKey(key) && size >= capacity) throw RejectedExecutionException("Swipe member capacity")
        return super.putIfAbsent(key, value)
    }
}
internal class SwipeNullableMap<K, V> : LinkedHashMap<K, V>() {
    @Synchronized override fun put(key: K, value: V): V? {
        if (!containsKey(key) && size >= 128) throw RejectedExecutionException("Swipe getter capacity")
        return super.put(key, value)
    }
}
internal class SwipeWeakMap<K, V>(private val capacity: Int) : WeakHashMap<K, V>() {
    @Synchronized override fun put(key: K, value: V): V? {
        if (!containsKey(key) && size >= capacity) {
            val entries = entries.iterator()
            if (entries.hasNext()) { entries.next(); entries.remove() }
        }
        return super.put(key, value)
    }
}