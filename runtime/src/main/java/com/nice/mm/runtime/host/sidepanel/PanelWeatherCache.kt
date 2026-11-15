package com.nice.mm.runtime.host.sidepanel

import android.content.SharedPreferences
import android.util.AtomicFile
import com.nice.mm.runtime.host.HostEnvironment
import java.io.File
import org.json.JSONObject

/** Expendable weather cache. Loaded by the installer, written only by weather workers. */
internal class PanelWeatherCache(owner: PanelServices) : SharedPreferences {
    private val file = AtomicFile(File(owner.application.cacheDir, "nice-side-weather.json"))
    @Volatile
    private var values: Map<String, String> =
        runCatching {
                HostEnvironment.requireWorker()
                val json = file.openRead().use { JSONObject(PanelHttp.readText(it, 512 * 1024)) }
                json.keys().asSequence().take(16).associateWith { json.getString(it) }
            }
            .getOrDefault(emptyMap())

    override fun getAll(): Map<String, *> = values

    override fun getString(key: String?, defValue: String?) = values[key] ?: defValue

    override fun contains(key: String?) = values.containsKey(key)

    override fun getStringSet(key: String?, defValues: MutableSet<String>?) = defValues

    override fun getInt(key: String?, defValue: Int) = defValue

    override fun getLong(key: String?, defValue: Long) = defValue

    override fun getFloat(key: String?, defValue: Float) = defValue

    override fun getBoolean(key: String?, defValue: Boolean) = defValue

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener
    ) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener
    ) = Unit

    override fun edit(): SharedPreferences.Editor =
        object : SharedPreferences.Editor {
            private val changes = linkedMapOf<String, String?>()
            private var clear = false

            override fun putString(key: String, value: String?) = apply { changes[key] = value }

            override fun remove(key: String) = apply { changes[key] = null }

            override fun clear() = apply { clear = true }

            override fun putStringSet(key: String, values: MutableSet<String>?) =
                throw UnsupportedOperationException()

            override fun putInt(key: String, value: Int) = throw UnsupportedOperationException()

            override fun putLong(key: String, value: Long) = throw UnsupportedOperationException()

            override fun putFloat(key: String, value: Float) = throw UnsupportedOperationException()

            override fun putBoolean(key: String, value: Boolean) =
                throw UnsupportedOperationException()

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                HostEnvironment.requireWorker()
                synchronized(this@PanelWeatherCache) {
                    val next = (if (clear) linkedMapOf() else LinkedHashMap(values))
                    changes.forEach { (key, value) ->
                        if (value == null) next.remove(key) else next[key] = value
                    }
                    while (next.size > 16) next.remove(next.keys.first())
                    val bytes = JSONObject(next as Map<*, *>).toString().toByteArray(Charsets.UTF_8)
                    require(bytes.size <= 512 * 1024)
                    var stream: java.io.FileOutputStream? = null
                    try {
                        stream = file.startWrite()
                        stream.write(bytes)
                        file.finishWrite(stream)
                        values = next.toMap()
                    } catch (failure: Exception) {
                        file.failWrite(stream)
                        throw failure
                    }
                }
            }
        }
}
