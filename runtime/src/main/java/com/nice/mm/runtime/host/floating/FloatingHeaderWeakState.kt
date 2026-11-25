package com.nice.mm.runtime.host.floating

import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * Bounded main-thread cache. Weak values are used only for objects retained by a live
 * view (listeners, view state, descendants); scalar baselines remain strong. Admission
 * fails before UI mutation so a missing cache entry cannot silently leak a listener.
 */
internal class FloatingHeaderWeakState<K : Any, V : Any>(
    private val weakValues: Boolean = false,
    private val limit: Int = 512,
) : AbstractMutableMap<K, V>() {
    init { require(limit > 0) }
    private val valuesByKey = WeakHashMap<K, Any>()
    @Suppress("UNCHECKED_CAST")
    private fun value(stored: Any?): V? = if (weakValues) (stored as? WeakReference<V>)?.get() else stored as? V
    private fun prune() { if (weakValues) valuesByKey.entries.removeAll { value(it.value) == null } }
    override fun get(key: K): V? = value(valuesByKey[key])
    override fun containsKey(key: K): Boolean = get(key) != null
    override fun put(key: K, value: V): V? {
        val old = get(key)
        if (old == null) {
            prune()
            check(valuesByKey.size < limit) { "Floating header state capacity exceeded" }
        }
        valuesByKey[key] = if (weakValues) WeakReference(value) else value
        return old
    }
    override fun remove(key: K): V? = value(valuesByKey.remove(key))
    override fun clear() = valuesByKey.clear()
    override val size: Int get() { prune(); return valuesByKey.size }
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>>
        get() = object : AbstractMutableSet<MutableMap.MutableEntry<K, V>>() {
            override val size: Int get() = this@FloatingHeaderWeakState.size
            override fun add(element: MutableMap.MutableEntry<K, V>): Boolean = throw UnsupportedOperationException()
            override fun iterator(): MutableIterator<MutableMap.MutableEntry<K, V>> {
                prune()
                val snapshot = valuesByKey.keys.mapNotNull { key -> get(key)?.let { key to it } }.iterator()
                var last: K? = null
                return object : MutableIterator<MutableMap.MutableEntry<K, V>> {
                    override fun hasNext() = snapshot.hasNext()
                    override fun next(): MutableMap.MutableEntry<K, V> {
                        val (entryKey, entryValue) = snapshot.next()
                        last = entryKey
                        return object : MutableMap.MutableEntry<K, V> {
                            override val key = entryKey
                            override val value: V get() = this@FloatingHeaderWeakState[key] ?: entryValue
                            override fun setValue(newValue: V): V {
                                val previous = value
                                this@FloatingHeaderWeakState[key] = newValue
                                return previous
                            }
                            override fun equals(other: Any?) = other is Map.Entry<*, *> && key == other.key && value == other.value
                            override fun hashCode() = key.hashCode() xor value.hashCode()
                        }
                    }
                    override fun remove() {
                        val key = checkNotNull(last) { "next must precede remove" }
                        this@FloatingHeaderWeakState.remove(key)
                        last = null
                    }
                }
            }
        }
}
