package com.nice.mm.runtime.host.groupbar

import android.content.Context
import com.nice.mm.core.feature.PinnedGroupSettings as S
import org.json.JSONArray
import org.json.JSONObject

data class BarGroup(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    val members: Set<String> = emptySet(),
) {
    val fixed: Boolean
        get() = id in GroupBarStore.fixedNames
}

object GroupBarStore {
    const val ID = "pinned_groups"
    const val PREFS = "pinned_groups"
    const val ENABLE = "enable"
    const val STYLE = "style"
    const val ALPHA = "transparency"
    const val GROUPS = "groups"
    const val NEXT = "next_number"
    const val MAX = 10
    val fixedNames =
        linkedMapOf(
            "all" to "全部",
            "friends" to "好友",
            "rooms" to "群聊",
            "official" to "公众号",
            "unread" to "未读",
        )

    internal fun prefs(context: Context): android.content.SharedPreferences =
        GroupBarServices.of(context).preferences

    fun normalize(input: List<BarGroup>): List<BarGroup> {
        val seen = HashSet<String>()
        val result = ArrayList<BarGroup>()
        for (group in input) {
            if (group.id.isBlank() || !seen.add(group.id)) continue
            if (group.id !in fixedNames && result.count { !it.fixed } >= MAX - fixedNames.size)
                continue
            result +=
                group.copy(
                    name = fixedNames[group.id] ?: group.name.trim().take(20).ifBlank { "分组" },
                    members =
                        if (group.fixed) emptySet()
                        else group.members.filterTo(linkedSetOf()) { it.isNotBlank() },
                )
        }
        fixedNames.forEach { (id, name) -> if (seen.add(id)) result += BarGroup(id, name) }
        return result
    }

    /** Strict persistence boundary; decoding still repairs partial older lists like the source. */
    @JvmStatic
    fun validate(text: String) {
        require(text.length <= S.MAX_GROUPS_CHARS) { "Pinned group text capacity" }
        val parser = org.json.JSONTokener(text)
        val array = parser.nextValue() as? JSONArray ?: error("Pinned groups must be an array")
        require(parser.nextClean() == '\u0000' && array.length() <= MAX) { "Pinned group count" }
        val ids = HashSet<String>()
        var custom = 0
        for (index in 0 until array.length()) {
            val item = array.getJSONObject(index)
            require(
                item.keys().asSequence().all { it in setOf("id", "name", "enabled", "members") }
            ) {
                "Unknown pinned group field"
            }
            val id = item.get("id") as? String ?: error("Invalid pinned group id")
            val name = item.get("name") as? String ?: error("Invalid pinned group name")
            require(
                id.isNotBlank() &&
                    id.length <= 128 &&
                    ids.add(id) &&
                    name.isNotBlank() &&
                    name.length <= 20
            ) {
                "Invalid pinned group identity"
            }
            if (id !in fixedNames) require(++custom <= 5) { "Pinned custom group capacity" }
            require(item.get("enabled") is Boolean) { "Invalid pinned group switch" }
            val members = item.getJSONArray("members")
            require(members.length() <= 20000 && (id !in fixedNames || members.length() == 0)) {
                "Pinned member capacity"
            }
            val seen = HashSet<String>()
            for (member in 0 until members.length()) {
                val value = members.get(member) as? String ?: error("Invalid pinned group member")
                require(value.isNotBlank() && value.length <= 512 && seen.add(value)) {
                    "Invalid pinned group member"
                }
            }
        }
    }

    fun decode(text: String): List<BarGroup> = runCatching {
        val array = JSONArray(text)
        normalize(
            (0 until array.length()).map { i ->
                val item = array.getJSONObject(i)
                val members = item.optJSONArray("members") ?: JSONArray()
                BarGroup(
                    item.getString("id"),
                    item.optString("name"),
                    item.optBoolean("enabled", true),
                    (0 until members.length()).map { members.getString(it) }.toSet(),
                )
            }
        )
    }
        .getOrElse { normalize(emptyList()) }

    fun encode(groups: List<BarGroup>): String =
        JSONArray()
            .apply {
                normalize(groups).forEach { group ->
                    put(
                        JSONObject()
                            .put("id", group.id)
                            .put("name", group.name)
                            .put("enabled", group.enabled)
                            .put("members", JSONArray(group.members.toList()))
                    )
                }
            }
            .toString()
}
