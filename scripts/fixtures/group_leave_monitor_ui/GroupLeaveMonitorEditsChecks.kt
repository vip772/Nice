package com.nice.mm.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.GroupLeaveMonitorSettings as S
import com.nice.mm.runtime.config.GroupLeaveMonitorConfig
import org.json.JSONArray
import org.json.JSONObject

object GroupLeaveMonitorEditsChecks {
    private var assertions = 0
    private fun check(ok: Boolean, message: String) { assertions++; if (!ok) throw AssertionError(message) }
    private fun apply(config: Map<String, Any>, patch: Map<SettingKey<*>, Any>) = config + patch.mapKeys { it.key.id() }
    @JvmStatic fun main(args: Array<String>) {
        val original = S.ALL_SETTINGS.associate { it.id() to it.defaultValue() }
        val fresh = newMonitorTemplate("A", "模板 1", original)
        check(fresh.getString("joinText") == S.DEFAULT_JOIN_TEXT, "source current global text copied")
        check(fresh.getBoolean("enabled") && fresh.getBoolean("joinEnabled"), "source default flags")
        check(fresh.keySet() == setOf("id", "name", "enabled", "joinEnabled", "leftEnabled", "promptType", "bothOrder", "joinText", "leftText", "joinCardTitle", "joinCardDesc", "leftCardTitle", "leftCardDesc"), "no media or fine delay in new template")
        val custom = original + mapOf(S.JOIN_REPLY_ENABLE.id() to false, S.JOIN_TEXT.id() to "GLOBAL", S.BOTH_ORDER.id() to "card_first")
        val copied = newMonitorTemplate("B", "模板 2", custom)
        check(copied.getString("joinText") == "GLOBAL" && !copied.getBoolean("joinEnabled") && copied.getString("bothOrder") == "card_first", "all live global options cloned")
        val group = MonitorReplyTarget("g@chatroom", false)
        val values = original + mapOf(S.LISTEN_GROUPS.id() to "g@chatroom|h@chatroom", S.JOIN_DISABLED_GROUPS.id() to "g@chatroom", S.LEFT_DISABLED_GROUPS.id() to "h@chatroom",
            S.NOTICE_GROUPS.id() to "g@chatroom|notice@chatroom", S.GROUP_OVERRIDES.id() to "{\"g@chatroom\":{\"joinText\":\"OLD\"},\"h@chatroom\":{\"leftText\":\"KEEP\"}}",
            S.REPLY_TEMPLATES.id() to JSONArray().put(fresh).put(copied).toString())
        val draft = JSONObject(group.read(values).toString()).put("joinText", "DRAFT").put("leftText", "LEFT").put("promptType", "both")
        check(group.read(values)!!.getString("joinText") == "OLD", "typing draft leaves persistent snapshot unchanged")
        val saved = apply(values, monitorSaveReplyDraft(values, group, draft, true, false))
        check(group.read(saved)!!.getString("joinText") == "DRAFT" && group.read(saved)!!.getString("leftText") == "LEFT", "one save publishes all draft fields")
        check(saved[S.JOIN_DISABLED_GROUPS.id()] == "" && saved[S.LEFT_DISABLED_GROUPS.id()] == "h@chatroom|g@chatroom", "save event flags retains other groups")
        check(monitorObject(saved.getValue(S.GROUP_OVERRIDES.id()) as String).getJSONObject("h@chatroom").getString("leftText") == "KEEP", "save does not overwrite other group")
        val bound = saved + (S.REPLY_TEMPLATE_BINDINGS.id() to monitorBindGroups(saved, linkedMapOf("g@chatroom" to "G", "h@chatroom" to "H"), "A"))
        val updated = monitorArray(monitorBindGroups(bound, mapOf("g@chatroom" to "G2"), "B"))
        check(updated.length() == 2 && updated.getJSONObject(0).getString("templateId") == "B" && updated.getJSONObject(1).getString("templateId") == "A", "binding upsert preserves unselected groups and stable identity")
        val deletedTemplate = apply(bound, monitorDeleteTemplate(bound, "A"))
        check(monitorArray(deletedTemplate[S.REPLY_TEMPLATES.id()] as String).length() == 1 && monitorArray(deletedTemplate[S.REPLY_TEMPLATE_BINDINGS.id()] as String).length() == 0, "delete template also clears its bindings")
        val deleted = apply(bound, monitorDeleteGroups(bound, listOf("g@chatroom")))
        check(deleted[S.NOTICE_GROUPS.id()] == values[S.NOTICE_GROUPS.id()], "delete listener preserves independent notice groups")
        check(deleted[S.LISTEN_GROUPS.id()] == "h@chatroom" && !monitorObject(deleted[S.GROUP_OVERRIDES.id()] as String).has("g@chatroom"), "delete clears listener and own override")
        check(monitorArray(deleted[S.REPLY_TEMPLATE_BINDINGS.id()] as String).length() == 1, "delete preserves other binding")
        val allDeleted = apply(bound, monitorDeleteGroups(bound, listOf("g@chatroom", "h@chatroom")))
        check(allDeleted[S.LISTEN_GROUPS.id()] == "" && monitorArray(allDeleted[S.REPLY_TEMPLATE_BINDINGS.id()] as String).length() == 0, "batch delete accumulates all keys atomically")
        GroupLeaveMonitorConfig.validateConfiguration(saved)
        try { monitorBindGroups(original, mapOf("g@chatroom" to "G"), "missing"); throw AssertionError("missing template accepted") }
        catch (_: IllegalArgumentException) { assertions++ }
        for ((selection, expected) in listOf(TextRange(0) to "%time%abcd", TextRange(2) to "ab%time%cd", TextRange(1, 3) to "a%time%d", TextRange(3, 1) to "a%time%d", TextRange(4) to "abcd%time%")) {
            val result = insertMonitorVariable(TextFieldValue("abcd", selection), "%time%")
            check(result.text == expected && result.selection.collapsed && result.selection.start == expected.indexOf("%time%") + 6, "variable replaces selection and restores cursor: $selection")
        }
        check(monitorLeaveVariables.size == 7 && monitorInviteVariables.size == 9 && monitorReplyVariables.size == 10, "complete source variable palettes")
        for (variable in monitorReplyVariables + monitorLeaveVariables + monitorInviteVariables) {
            val result = insertMonitorVariable(TextFieldValue("前后", TextRange(1)), variable.token)
            check(result.text == "前${variable.token}后", "clickable token inserted verbatim")
        }
        check(monitorReplyVariables.takeLast(2).map { it.token } == listOf("[AtWx=%userWxid%]", "[AtWx=]"), "native mention placeholders preserved")
        check(monitorGroupUnion(bound).containsAll(listOf("g@chatroom", "h@chatroom", "notice@chatroom")), "union counts independent lists")
        println("PASS $assertions current compiled UI helper checks: draft/save/back separation, complete template cloning, atomic deletion/bindings, other-group isolation, all source variables and cursor ranges; no Android layout/ART acceptance")
    }
}