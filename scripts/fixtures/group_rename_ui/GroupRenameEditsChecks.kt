package com.nice.mm.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.GroupRenameMonitorSettings as S
import com.nice.mm.core.grouprename.GroupRenameConfig as C

object GroupRenameEditsChecks {
    private var assertions = 0
    private fun check(ok: Boolean, message: String) { assertions++; if (!ok) throw AssertionError(message) }
    private fun apply(values: Map<String, Any>, patch: Map<SettingKey<*>, Any>) = values + patch.mapKeys { it.key.id() }
    private fun rejected(action: () -> Unit) {
        try { action(); throw AssertionError("stale/missing target accepted") }
        catch (_: IllegalArgumentException) { assertions++ }
    }
    @JvmStatic fun main(args: Array<String>) {
        val defaults = S.ALL_SETTINGS.associate { it.id() to it.defaultValue() }
        val a = C.Template("A", "模板 A", true, 5, "both", "card_first", "TEXT", "TITLE", "DESC")
        val b = C.Template("B", "模板 B", false, 0, "text", "text_first", "B", "", "")
        val g = C.Rule("g@chatroom", "备注", "A", "both", "card_first", "", null, "OWN")
        val h = C.Rule("h@chatroom", "另一个群", "B", "global", "text_first", null, "H", null)
        val initial = defaults + mapOf(S.LISTEN_GROUPS.id() to "g@chatroom|h@chatroom",
            S.NOTICE_GROUPS.id() to "g@chatroom|notice@chatroom", S.TEMPLATES.id() to C.encodeTemplates(listOf(a,b)),
            S.GROUP_RULES.id() to C.encodeRules(listOf(g,h)))
        val withOther = apply(initial, saveRenameTemplate(initial, C.Template("C", "并发新增", true, 600, "card", "text_first", "", "T", "D"), true))
        val editedA = C.Template("A", "已改名", false, 12, "both", "text_first", "NEW", "CARD", "DESCRIPTION")
        val updated = apply(withOther, saveRenameTemplate(withOther, editedA, false))
        check(renameTemplates(updated).map { it.id() }.toSet() == setOf("A","B","C"), "save preserves unrelated latest templates")
        check(renameTemplates(updated).first { it.id() == "A" } == editedA, "complete draft saved")
        rejected { saveRenameTemplate(defaults, a, false) }
        rejected { saveRenameRule(defaults, g) }
        rejected { saveRenameRule(initial + (S.TEMPLATES.id() to C.encodeTemplates(listOf(b))), g) }
        val ruleEdit = C.Rule("g@chatroom", "新备注", "B", "card", "text_first", null, "", "NEW")
        val saved = apply(updated, saveRenameRule(updated, ruleEdit))
        check(renameRules(saved).first { it.groupId() == "h@chatroom" } == h, "unrelated rule preserved")
        check(renameRules(saved).first { it.groupId() == "g@chatroom" } == ruleEdit, "inherit-null and explicit-empty preserved")
        val deletedTemplate = apply(initial, deleteRenameTemplate(initial, "A"))
        val unbound = renameRules(deletedTemplate).first { it.groupId() == "g@chatroom" }
        check(unbound.templateId().isEmpty() && unbound.text() == "" && unbound.cardTitle() == null && unbound.cardDesc() == "OWN", "delete unbinds but preserves overrides")
        check(renameRules(deletedTemplate).first { it.groupId() == "h@chatroom" } == h && renameTemplates(deletedTemplate) == listOf(b), "delete preserves other template/group")
        val deleted = apply(initial, deleteRenameGroups(initial, setOf("g@chatroom")))
        check(renameGroups(deleted) == setOf("h@chatroom") && renameRules(deleted) == listOf(h), "group delete atomic with rules")
        check(deleted[S.NOTICE_GROUPS.id()] == initial[S.NOTICE_GROUPS.id()], "independent notice selection preserved")
        val picked = apply(initial, selectRenameGroups(initial, linkedSetOf("h@chatroom", "new@chatroom")))
        check(renameGroups(picked) == setOf("h@chatroom","new@chatroom") && renameRules(picked) == listOf(h), "picker clears stale bindings")
        val bound = apply(initial, bindRenameGroups(initial, setOf("g@chatroom","h@chatroom","deleted@chatroom"), "B", emptyMap()))
        check(renameRules(bound).size == 2 && renameRules(bound).all { it.templateId() == "B" }, "batch binds only current listening groups")
        check(renameRules(bound).first { it.groupId() == "g@chatroom" }.text() == "", "batch retains explicit empty")
        val cleared = apply(bound, bindRenameGroups(bound, setOf("g@chatroom"), "", emptyMap()))
        check(renameRules(cleared).first { it.groupId() == "g@chatroom" }.templateId().isEmpty(), "batch unbind")
        rejected { bindRenameGroups(initial, setOf("g@chatroom"), "missing", emptyMap()) }
        val full = (0 until C.MAX_TEMPLATES).map { C.Template("T$it", "模板", true, 0, "text", "text_first", "", "", "") }
        rejected { saveRenameTemplate(defaults + (S.TEMPLATES.id() to C.encodeTemplates(full)), a, true) }
        for ((selection, expected) in listOf(TextRange(0) to "%time%abcd", TextRange(2) to "ab%time%cd", TextRange(1,3) to "a%time%d", TextRange(3,1) to "a%time%d", TextRange(4) to "abcd%time%")) {
            val inserted = insertRenameVariable(TextFieldValue("abcd", selection), "%time%")
            check(inserted.text == expected && inserted.selection.collapsed && inserted.selection.start == expected.indexOf("%time%") + 6, "cursor selection replacement")
        }
        check(renameNoticeVariables.size == 10 && renameReplyVariables.size == 12, "complete source palettes")
        for (variable in renameReplyVariables) check(insertRenameVariable(TextFieldValue("前后", TextRange(1)), variable.token).text == "前${variable.token}后", "verbatim variable")
        check(renameReplyVariables.takeLast(2).map { it.token } == listOf("[AtWx=%userWxid%]", "[AtWx=]"), "mention syntax")
        for ((id,value) in updated) check(S.ALL_SETTINGS.first { it.id() == id }.accepts(value), "schema accepts patch")
        println("PASS $assertions compiled rename UI checks: live snapshots, stale/capacity rejection, atomic delete/picker/batch, inherit vs empty, variables/cursor; not device rendering")
    }
}
