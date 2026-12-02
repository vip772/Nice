package com.nice.mm.ui

import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.GroupLeaveMonitorSettings as S
import org.json.JSONArray
import org.json.JSONObject

/** Stable identities and field patches keep an asynchronous picker from replaying an old object. */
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

    /** Called by the settings worker with its fresh stored configuration, never Compose state. */
    fun withoutMedia(configuration: Map<String, Any>, field: String): Map<String, Any> =
        configuration + patch(configuration, field, JSONArray()).mapKeys { it.key.id() }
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

/** Source newGroupLeaveTemplate copies the current global content, including custom media/delays. */
internal fun newMonitorTemplate(id: String, name: String, configuration: Map<String, Any>): JSONObject = JSONObject().apply {
    fun <T : Any> value(key: SettingKey<T>): T = key.type().cast(configuration[key.id()]) ?: key.defaultValue()
    put("id", id)
    put("name", name)
    put("enabled", true)
    put("joinEnabled", value(S.JOIN_REPLY_ENABLE))
    put("leftEnabled", value(S.LEFT_REPLY_ENABLE))
    put("promptType", value(S.PROMPT_TYPE))
    put("bothOrder", value(S.BOTH_ORDER))
    for ((field, key) in listOf(
        "joinText" to S.JOIN_TEXT, "leftText" to S.LEFT_TEXT,
        "joinCardTitle" to S.JOIN_CARD_TITLE, "joinCardDesc" to S.JOIN_CARD_DESC,
        "leftCardTitle" to S.LEFT_CARD_TITLE, "leftCardDesc" to S.LEFT_CARD_DESC,
        "mediaOrder" to S.MEDIA_ORDER, "mediaSequence" to S.MEDIA_SEQUENCE,
        "joinFavorites" to S.JOIN_FAVORITES, "leftFavorites" to S.LEFT_FAVORITES,
    )) put(field, value(key))
    put("mediaMode", "custom")
    for ((field, key) in monitorMediaKeys) put(field, monitorArray(value(key)))
    put("delayMode", "custom")
    for ((field, key) in monitorDelayKeys) put(field, value(key))
}

internal val monitorMediaKeys = listOf(
    "joinImages" to S.JOIN_IMAGES, "leftImages" to S.LEFT_IMAGES,
    "joinVoices" to S.JOIN_VOICES, "leftVoices" to S.LEFT_VOICES,
    "joinEmojis" to S.JOIN_EMOJIS, "leftEmojis" to S.LEFT_EMOJIS,
    "joinVideos" to S.JOIN_VIDEOS, "leftVideos" to S.LEFT_VIDEOS,
    "joinFiles" to S.JOIN_FILES, "leftFiles" to S.LEFT_FILES,
)

internal val monitorDelayKeys = listOf(
    "promptDelayMs" to S.PROMPT_DELAY_MS, "imageDelayMs" to S.IMAGE_DELAY_MS,
    "voiceDelayMs" to S.VOICE_DELAY_MS, "emojiDelayMs" to S.EMOJI_DELAY_MS,
    "videoDelayMs" to S.VIDEO_DELAY_MS, "fileDelayMs" to S.FILE_DELAY_MS,
    "favoriteDelayMs" to S.FAVORITE_DELAY_MS,
)

internal fun monitorToggleFavoritePage(selected: List<String>, pageIds: List<String>): List<String>? {
    val selectedPage = pageIds.isNotEmpty() && pageIds.all { it in selected }
    val ids = pageIds.toSet()
    val next = if (selectedPage) selected.filterNot { it in ids }
        else selected + pageIds.filterNot { it in selected }
    return next.takeIf { it.size <= 64 }
}

internal fun monitorFavoriteChecked(selected: List<String>, id: String): Boolean {
    val identity = id.toLongOrNull() ?: return false
    return selected.any { it.toLongOrNull() == identity }
}

/** Opening a picker keeps duplicates; only an explicit toggle removes or adds that identity. */
internal fun monitorToggleFavorite(selected: List<String>, id: String): List<String>? {
    val identity = id.toLongOrNull()?.takeIf { it > 0 } ?: return null
    val next = if (monitorFavoriteChecked(selected, id)) selected.filterNot { it.toLongOrNull() == identity } else selected + id
    return next.takeIf { it.size <= 64 }
}

internal fun monitorRemoveMedia(encoded: String, index: Int, reference: String): String {
    val array = monitorArray(encoded)
    if (index in 0 until array.length() && array.optString(index) == reference) array.remove(index)
    return array.toString()
}
