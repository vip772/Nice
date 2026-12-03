package com.nice.mm.ui

import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.GroupLeaveMonitorSettings as S
import org.json.JSONArray
import org.json.JSONObject

/** Stable rule identities merge each field into the latest configuration. */
internal data class MonitorReplyTarget(val id: String, val template: Boolean) {
    val key: SettingKey<String> get() = if (template) S.REPLY_TEMPLATES else S.GROUP_OVERRIDES
    val identity: String get() = "${if (template) "template" else "group"}:$id"

    fun read(configuration: Map<String, Any>): JSONObject? {
        val encoded = configuration[key.id()] as? String ?: key.defaultValue()
        if (!template) return monitorObject(encoded).optJSONObject(id) ?: JSONObject()
        val templates = monitorArray(encoded)
        return (0 until templates.length()).firstNotNullOfOrNull { index ->
            templates.optJSONObject(index)?.takeIf { it.optString("id") == id }
        }
    }

    fun patch(configuration: Map<String, Any>, field: String, value: Any?): Map<SettingKey<*>, Any> {
        val encoded = configuration[key.id()] as? String ?: key.defaultValue()
        if (template) {
            val templates = monitorArray(encoded)
            val index = (0 until templates.length()).firstOrNull {
                templates.optJSONObject(it)?.optString("id") == id
            } ?: error("模板已删除，请返回模板列表。")
            val item = templates.getJSONObject(index)
            if (value == null) item.remove(field) else item.put(field, value)
            return mapOf(key to templates.toString())
        }
        val root = monitorObject(encoded)
        val item = root.optJSONObject(id) ?: JSONObject()
        if (value == null) item.remove(field) else item.put(field, value)
        if (item.length() == 0) root.remove(id) else root.put(id, item)
        return mapOf(key to root.toString())
    }


}

internal fun monitorObject(value: String): JSONObject =
    if (value.isBlank()) JSONObject() else JSONObject(value)

internal fun monitorArray(value: String): JSONArray =
    if (value.isBlank()) JSONArray() else JSONArray(value)

internal fun monitorIds(value: String): List<String> =
    value.split('|', ',').map(String::trim).filter(String::isNotEmpty)

internal fun monitorGroupUnion(configuration: Map<String, Any>): Set<String> {
    val groups = linkedSetOf<String>()
    for (key in listOf(S.NOTICE_GROUPS, S.LISTEN_GROUPS, S.JOIN_DISABLED_GROUPS, S.LEFT_DISABLED_GROUPS)) {
        groups += monitorIds(configuration[key.id()] as? String ?: key.defaultValue())
    }
    groups += monitorObject(configuration[S.GROUP_OVERRIDES.id()] as? String ?: "{}").keys().asSequence()
    return groups
}

internal fun monitorDeleteGroup(configuration: Map<String, Any>, groupId: String): Map<SettingKey<*>, Any> {
    val root = monitorObject(configuration[S.GROUP_OVERRIDES.id()] as? String ?: "{}")
    root.remove(groupId)
    val bindings = monitorArray(configuration[S.REPLY_TEMPLATE_BINDINGS.id()] as? String ?: "[]")
    val nextBindings = JSONArray()
    for (index in 0 until bindings.length()) {
        val binding = bindings.getJSONObject(index)
        if (binding.optString("groupId") != groupId) nextBindings.put(binding)
    }
    val changes = linkedMapOf<SettingKey<*>, Any>(S.GROUP_OVERRIDES to root.toString(), S.REPLY_TEMPLATE_BINDINGS to nextBindings.toString())
    for (key in listOf(S.LISTEN_GROUPS, S.JOIN_DISABLED_GROUPS, S.LEFT_DISABLED_GROUPS)) {
        changes[key] = monitorIds(configuration[key.id()] as? String ?: "").filterNot { it == groupId }.joinToString("|")
    }
    return changes
}

internal fun monitorDeleteTemplate(configuration: Map<String, Any>, id: String): Map<SettingKey<*>, Any> {
    val templates = monitorArray(configuration[S.REPLY_TEMPLATES.id()] as? String ?: "[]")
    val bindings = monitorArray(configuration[S.REPLY_TEMPLATE_BINDINGS.id()] as? String ?: "[]")
    val nextTemplates = JSONArray()
    val nextBindings = JSONArray()
    for (index in 0 until templates.length()) {
        val item = templates.getJSONObject(index)
        if (item.optString("id") != id) nextTemplates.put(item)
    }
    for (index in 0 until bindings.length()) {
        val item = bindings.getJSONObject(index)
        if (item.optString("templateId") != id) nextBindings.put(item)
    }
    return mapOf(S.REPLY_TEMPLATES to nextTemplates.toString(), S.REPLY_TEMPLATE_BINDINGS to nextBindings.toString())
}

internal fun monitorBindGroups(configuration: Map<String, Any>, groups: Map<String, String>, templateId: String): String {
    val templates = monitorArray(configuration[S.REPLY_TEMPLATES.id()] as? String ?: "[]")
    require((0 until templates.length()).any { templates.getJSONObject(it).optString("id") == templateId })
    val bindings = monitorArray(configuration[S.REPLY_TEMPLATE_BINDINGS.id()] as? String ?: "[]")
    val next = LinkedHashMap<String, JSONObject>()
    for (index in 0 until bindings.length()) {
        val item = bindings.getJSONObject(index)
        next[item.getString("groupId")] = item
    }
    for ((id, label) in groups) next[id] = JSONObject().put("groupId", id).put("label", label).put("templateId", templateId)
    return JSONArray(next.values.toList()).toString()
}

/** New templates copy the current global text/card rules, as in the source implementation. */
internal fun newMonitorTemplate(id: String, name: String, configuration: Map<String, Any>): JSONObject = JSONObject().apply {
    fun <T : Any> value(key: SettingKey<T>): T = key.type().cast(configuration[key.id()]) ?: key.defaultValue()
    put("id", id)
    put("name", name)
    put("enabled", true)
    put("joinEnabled", value(S.JOIN_REPLY_ENABLE))
    put("leftEnabled", value(S.LEFT_REPLY_ENABLE))
    put("promptType", value(S.PROMPT_TYPE))
    put("bothOrder", value(S.BOTH_ORDER))
    for ((field, key) in monitorReplyFields) put(field, value(key))
}

internal val monitorReplyFields = listOf(
    "joinText" to S.JOIN_TEXT, "leftText" to S.LEFT_TEXT,
    "joinCardTitle" to S.JOIN_CARD_TITLE, "joinCardDesc" to S.JOIN_CARD_DESC,
    "leftCardTitle" to S.LEFT_CARD_TITLE, "leftCardDesc" to S.LEFT_CARD_DESC,
)

/** One atomic Save patch; the source snapshot is never mutated and other groups are retained. */
internal fun monitorSaveReplyDraft(configuration: Map<String, Any>, target: MonitorReplyTarget, draft: JSONObject,
    join: Boolean? = null, left: Boolean? = null): Map<SettingKey<*>, Any> {
    var latest = configuration
    val result = linkedMapOf<SettingKey<*>, Any>()
    for (field in draft.keys().asSequence()) {
        val patch = target.patch(latest, field, draft.get(field))
        result.putAll(patch)
        latest = latest + patch.mapKeys { it.key.id() }
    }
    if (!target.template) for ((key, enabled) in listOf(S.JOIN_DISABLED_GROUPS to join, S.LEFT_DISABLED_GROUPS to left)) {
        if (enabled == null) continue
        val ids = monitorIds(configuration[key.id()] as? String ?: "")
        result[key] = (if (enabled) ids.filterNot { it == target.id } else (ids + target.id).distinct()).joinToString("|")
    }
    return result
}
internal fun saveMonitorPatch(model: com.nice.mm.SettingsModel, changes: Map<SettingKey<*>, Any>, deferred: Boolean = false): Boolean {
    if (model.busy || changes.any { (key, value) -> !key.accepts(value) }) return false
    val entry = changes.entries.singleOrNull()
    if (deferred && entry != null && entry.value is String) {
        @Suppress("UNCHECKED_CAST")
        model.update(entry.key as SettingKey<String>, entry.value as String, deferred = true)
    } else model.updateAll(changes)
    return true
}

internal fun monitorDeleteGroups(configuration: Map<String, Any>, ids: Collection<String>): Map<SettingKey<*>, Any> {
    var latest = configuration
    val patch = linkedMapOf<SettingKey<*>, Any>()
    for (id in ids) {
        val next = monitorDeleteGroup(latest, id)
        patch.putAll(next)
        latest = latest + next.mapKeys { it.key.id() }
    }
    return patch
}
