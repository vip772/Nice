package com.nice.mm.runtime.host.profile

import com.nice.mm.core.feature.FeatureContext

/** LRU data stays in the feature's shared entry/byte budget, including nested payloads. */
internal class ProfileCache<K : Any, V : Any>(
    context: FeatureContext,
    private val limit: Int,
    private val weight: (K, V) -> Long,
) : AbstractMutableMap<K, V>(), AutoCloseable {
    private val retained = context.cache<K, V>()
    private val order = LinkedHashMap<K, V>(16, .75f, true)
    private var closed = false

    init {
        require(limit > 0)
        context.own(this)
    }

    override val entries: MutableSet<MutableMap.MutableEntry<K, V>>
        @Synchronized
        get() =
            order
                .map { (key, value) -> java.util.AbstractMap.SimpleEntry(key, value) }
                .toMutableSet()

    override val size: Int
        @Synchronized get() = order.size

    @Synchronized override fun containsKey(key: K) = order.containsKey(key)

    @Synchronized override fun get(key: K): V? = order[key]

    @Synchronized
    override fun put(key: K, value: V): V? {
        if (closed) return null
        val previous = remove(key)
        while (order.size >= limit) remove(order.keys.first())
        retained.put(key, value, weight(key, value).coerceAtLeast(128))
        order[key] = value
        return previous
    }

    @Synchronized
    override fun remove(key: K): V? {
        retained.remove(key)
        return order.remove(key)
    }

    @Synchronized
    override fun clear() {
        order.keys.toList().forEach(::remove)
    }

    @Synchronized
    override fun close() {
        closed = true
        clear()
        retained.close()
    }
}

internal fun profileTextBytes(value: String): Long = 64L + value.length * 2L

internal fun profileTimesBytes(times: Map<String, Long>): Long =
    128L + times.entries.sumOf { (key, _) -> 96L + profileTextBytes(key) }
