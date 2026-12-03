package com.nice.mm.runtime.host.grouprename

import com.nice.mm.core.grouprename.GroupRenameConfig

/** Source substitution order and alternatives, with capacity checked before appending expanded data. */
internal object GroupRenameText {
    val variables = listOf("%userName%", "%groupNickname%", "%oldGroupNickname%", "%newGroupNickname%",
        "%userWxid%", "%realNameTail%", "%gender%", "%region%", "%groupName%", "%time%")
    private val variablePatterns = variables.map { Regex(Regex.escape(it)) }
    private val tokenPattern = Regex(variables.sortedByDescending(String::length).joinToString("|", transform = Regex::escape))
    private val atPattern = Regex("\\[AtWx=([^\\]]+)]")
    data class At(val content: String, val members: List<String>)

    fun apply(value: String, values: Map<String, String>): String {
        var result = value
        // Preserve the source's sequential replacement semantics, including later tokens in values.
        for ((index, token) in variables.withIndex()) result = replace(result, variablePatterns[index], GroupRenameConfig.MAX_TEXT) {
            values[token].orEmpty()
        }
        return result
    }

    fun notice(value: String, values: Map<String, String>, color: String, room: String): String =
        replace(value, tokenPattern, GroupRenameConfig.MAX_TEXT * 6) {
            val raw = values[it.value].orEmpty()
            if (it.value == "%userWxid%")
                "<_wc_custom_link_ color=\"$color\" href=\"${escape(GroupRenameLinks.uri(raw, room))}\">${escape(raw)}</_wc_custom_link_>"
            else escape(raw)
        }

    fun choose(value: String): String {
        val choices = value.split("||").map(String::trim).filter(String::isNotEmpty)
        return if (choices.isEmpty()) "" else choices[kotlin.random.Random.nextInt(choices.size)]
    }

    fun parseAt(value: String, name: (String) -> String): At? {
        val members = ArrayList<String>()
        val content = replace(value, atPattern, GroupRenameConfig.MAX_TEXT) { match ->
            val id = match.groupValues[1].trim()
            if (id.isEmpty()) "" else { members.add(id); "@${name(id)}\u2005" }
        }
        if (members.isEmpty()) return null
        return At(content, members.distinct())
    }

    private fun replace(value: String, pattern: Regex, maximum: Int, render: (MatchResult) -> String): String {
        val output = StringBuilder(minOf(value.length, maximum))
        var at = 0
        for (match in pattern.findAll(value)) {
            val literal = match.range.first - at
            val replacement = render(match)
            require(literal <= maximum - output.length && replacement.length <= maximum - output.length - literal) {
                "Rename expanded text capacity"
            }
            output.append(value, at, match.range.first).append(replacement)
            at = match.range.last + 1
        }
        require(value.length - at <= maximum - output.length) { "Rename expanded text capacity" }
        return output.append(value, at, value.length).toString()
    }

    fun escape(value: String): String = buildString(value.length) {
        value.forEach { char ->
            append(when (char.code) {
                38 -> "&amp;"
                60 -> "&lt;"
                62 -> "&gt;"
                34 -> "&" + "quot;"
                39 -> "&" + "apos;"
                else -> char.toString()
            })
        }
    }
}
