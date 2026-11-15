package com.nice.mm.runtime.host.sidepanel

import android.content.SharedPreferences
import com.nice.mm.core.feature.HomeSidePanelSettings as S

/** Schema-backed memory view. Writes are coalesced on this owner's serial writer. */
internal class PanelPreferences(private val owner: PanelServices, initial: Map<String, Any>) :
    SharedPreferences, AutoCloseable {
    @Volatile private var values = initial.toMap()
    private val listeners =
        java.util.concurrent.CopyOnWriteArraySet<
            SharedPreferences.OnSharedPreferenceChangeListener
        >()

    override fun getAll(): Map<String, *> = values

    override fun getString(key: String?, fallback: String?) = values[key] as? String ?: fallback

    override fun getBoolean(key: String?, fallback: Boolean) = values[key] as? Boolean ?: fallback

    override fun getInt(key: String?, fallback: Int) = (values[key] as? Number)?.toInt() ?: fallback

    override fun getFloat(key: String?, fallback: Float) =
        values[key]?.toString()?.toFloatOrNull() ?: fallback

    override fun getLong(key: String?, fallback: Long) =
        (values[key] as? Number)?.toLong() ?: fallback

    override fun contains(key: String?) = values.containsKey(key)

    override fun getStringSet(key: String?, fallback: MutableSet<String>?) =
        fallback?.toMutableSet()

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener
    ) {
        check(listeners.size < 16)
        listeners.add(listener)
    }

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener
    ) {
        listeners.remove(listener)
    }

    @Synchronized
    fun replace(next: Map<String, Any>) {
        if (!owner.isActive()) return
        val changed = next.filter { values[it.key] != it.value }
        values = next.toMap()
        if (changed.isNotEmpty())
            owner.main.post {
                changed.keys.forEach { key ->
                    listeners.forEach { it.onSharedPreferenceChanged(this, key) }
                }
            }
    }

    @Synchronized
    private fun update(patch: Map<String, Any?>) {
        if (!owner.isActive()) return
        val next =
            patch
                .mapValues { (name, value) ->
                    val key = requireNotNull(S.BY_SOURCE_KEY[name])
                    (value ?: key.defaultValue()).also { require(key.accepts(it)) }
                }
                .filter { values[it.key] != it.value }
        if (next.isEmpty()) return
        values = values + next
        owner.persist(next)
        owner.main.post {
            next.keys.forEach { key ->
                listeners.forEach { it.onSharedPreferenceChanged(this, key) }
            }
        }
    }

    override fun edit(): SharedPreferences.Editor =
        object : SharedPreferences.Editor {
            private val patch = linkedMapOf<String, Any?>()

            override fun putString(key: String, value: String?) = apply { patch[key] = value }

            override fun putBoolean(key: String, value: Boolean) = apply { patch[key] = value }

            override fun putInt(key: String, value: Int) = apply { patch[key] = value }

            override fun putFloat(key: String, value: Float) = apply {
                patch[key] = value.toString()
            }

            override fun putLong(key: String, value: Long) = apply {
                if (S.BY_SOURCE_KEY.containsKey(key)) patch[key] = value.toInt()
            }

            override fun remove(key: String) = apply {
                if (S.BY_SOURCE_KEY.containsKey(key)) patch[key] = null
            }

            override fun clear() =
                throw UnsupportedOperationException("Owner settings cannot be cleared")

            override fun putStringSet(key: String, value: MutableSet<String>?) =
                throw UnsupportedOperationException()

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() = update(patch)
        }

    override fun close() {
        listeners.clear()
        values = emptyMap()
    }
}

internal object PanelStorage {
    fun preferences(
        context: android.content.Context,
        @Suppress("UNUSED_PARAMETER") name: String,
    ): SharedPreferences = PanelServices.of(context).weatherCache
}
