package com.nice.mm.runtime.host.groupbar

import android.content.SharedPreferences
import com.nice.mm.core.feature.PinnedGroupSettings as S

/** In-memory compatibility view; every persistent user value is validated by Nice's schema. */
internal class GroupBarPreferences(
    private val services: GroupBarServices,
    initial: Map<String, Any>,
) : SharedPreferences, AutoCloseable {
    @Volatile private var values = initial.toMap()
    private val listeners =
        java.util.concurrent.CopyOnWriteArraySet<
            SharedPreferences.OnSharedPreferenceChangeListener
        >()

    override fun getAll(): Map<String, *> = values

    override fun getString(key: String?, defValue: String?): String? =
        values[key] as? String ?: defValue

    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        defValues?.toMutableSet()

    override fun getInt(key: String?, defValue: Int) = values[key] as? Int ?: defValue

    override fun getLong(key: String?, defValue: Long) =
        (values[key] as? Number)?.toLong() ?: defValue

    override fun getFloat(key: String?, defValue: Float) =
        (values[key] as? Number)?.toFloat() ?: defValue

    override fun getBoolean(key: String?, defValue: Boolean) = values[key] as? Boolean ?: defValue

    override fun contains(key: String?) = values.containsKey(key)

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
        if (!services.isActive()) return
        val changed = next.keys.filter { values[it] != next[it] }
        values = next.toMap()
        if (changed.isNotEmpty())
            services.main.post { listeners.forEach { it.onSharedPreferenceChanged(this, null) } }
    }

    @Synchronized
    private fun applyChanges(patch: Map<String, Any?>) {
        if (!services.isActive()) return
        val accepted = patch.mapValues { (name, value) ->
            val key = requireNotNull(S.BY_SOURCE_KEY[name]) { "Unknown homepage setting" }
            // Runtime encodes/validates groups on its worker; the provider validates again at
            // commit.
            (value ?: key.defaultValue()).also { require(key.accepts(it)) }
        }
        val changed = accepted.filter { values[it.key] != it.value }
        if (changed.isEmpty()) return
        values = values + changed
        services.persist(changed)
        services.main.post {
            changed.keys.forEach { key ->
                listeners.forEach { it.onSharedPreferenceChanged(this, key) }
            }
        }
    }

    override fun edit(): SharedPreferences.Editor =
        object : SharedPreferences.Editor {
            private val patch = linkedMapOf<String, Any?>()

            override fun putString(key: String, value: String?) = apply { patch[key] = value }

            override fun putStringSet(key: String, values: MutableSet<String>?) =
                throw UnsupportedOperationException("Set setting unsupported")

            override fun putInt(key: String, value: Int) = apply { patch[key] = value }

            override fun putLong(key: String, value: Long) = apply { patch[key] = value.toInt() }

            override fun putFloat(key: String, value: Float) =
                throw UnsupportedOperationException("Use transform schema")

            override fun putBoolean(key: String, value: Boolean) = apply { patch[key] = value }

            override fun remove(key: String) = apply { patch[key] = null }

            override fun clear() =
                throw UnsupportedOperationException("Owner configuration cannot be cleared")

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                applyChanges(patch)
            }
        }

    override fun close() {
        listeners.clear()
        values = emptyMap()
    }
}
