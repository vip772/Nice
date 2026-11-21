package com.nice.mm.runtime.host.snsfake

import android.app.Application
import android.os.Bundle
import com.nice.mm.core.config.ConfigCodec
import com.nice.mm.core.config.ConfigSchema
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.SnsFakeSettings
import com.nice.mm.runtime.config.ConfigStore
import com.nice.mm.runtime.config.SnsFakeConfigProtocol
import com.nice.mm.runtime.host.HostEnvironment
import org.json.JSONArray
import org.json.JSONObject

/** Worker-only durable writes; hooks read immutable, account-specific snapshots. */
internal class FakeRecordStore(
    private val context: FeatureContext,
    private val application: Application,
    val account: String,
    private val sameAccount: () -> Boolean,
) {
    private data class Records(val rows: JSONObject, val forwardIds: Set<Long>)

    private val keys = SnsFakeSettings.keys(context.id())
    private val forwards = context.id() == SnsFakeSettings.FORWARD_ID
    private var raw = context.setting(keys.records())
    @Volatile private var records = prepare(JSONObject(raw).optJSONObject(account) ?: JSONObject())
    val enabled = context.setting(keys.enabled())
    val token = context.setting(keys.clear())

    private fun prepare(rows: JSONObject): Records {
        val ids = if (forwards) {
            java.util.Collections.unmodifiableSet(
                rows.keys().asSequence().mapNotNull { it.toULongOrNull()?.toLong() }.toSet()
            )
        } else emptySet()
        return Records(rows, ids)
    }

    fun snapshot(): JSONObject = records.rows
    fun post(id: Long): JSONObject? = records.rows.optJSONObject(java.lang.Long.toUnsignedString(id))
    fun forwardIds(): Set<Long> = records.forwardIds

    /** Compare the entire owner partition, preserving other accounts and every other feature. */
    @Synchronized fun change(acknowledge: Boolean = false, mutation: (JSONObject) -> Unit) {
        HostEnvironment.requireWorker()
        check(context.isActive() && sameAccount())
        val root = JSONObject(raw)
        val next = JSONObject(records.rows.toString())
        mutation(next)
        if (next.length() == 0) root.remove(account) else root.put(account, next)
        val encoded = root.toString()
        check(keys.records().accepts(encoded)) { "Moments record capacity" }
        val prepared = prepare(next)
        val request = Bundle().apply {
            putString("feature", context.id()); putString("before", raw); putString("after", encoded)
            putBoolean("enabled", enabled); putInt("token", token); putBoolean("acknowledge", acknowledge)
        }
        check(context.isActive() && sameAccount())
        val result = application.contentResolver.call(ConfigStore.URI, SnsFakeConfigProtocol.METHOD, null, request)
        check(result?.getBoolean("ok") == true) { "Moments record transaction conflict" }
        raw = encoded
        records = prepared
    }
    fun register(id: Long) = change { it.put(java.lang.Long.toUnsignedString(id), JSONObject()) }
    fun unregister(id: Long) = change { it.remove(java.lang.Long.toUnsignedString(id)) }
    fun replace(id: Long, value: JSONObject) = change { it.put(java.lang.Long.toUnsignedString(id), value) }
    fun updatePost(id: Long, update: (JSONObject) -> Unit) = change {
        val key = java.lang.Long.toUnsignedString(id)
        val post = it.optJSONObject(key)?.let { value -> JSONObject(value.toString()) } ?: JSONObject()
        update(post)
        if (post.length() == 0) it.remove(key) else it.put(key, post)
    }
    fun clearAcknowledged() = change(true) { target -> target.keys().asSequence().toList().forEach(target::remove) }
}
