package com.nice.mm.ui

import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.GroupRenameMonitorSettings as S
import com.nice.mm.core.grouprename.GroupRenameConfig as Config

/** Pure patches are evaluated against the latest snapshot, never a captured page list. */
internal fun renameTemplates(values: Map<String, Any>): List<Config.Template> =
    Config.templates(values[S.TEMPLATES.id()] as? String ?: "")
internal fun renameRules(values: Map<String, Any>): List<Config.Rule> =
    Config.rules(values[S.GROUP_RULES.id()] as? String ?: "")
internal fun renameGroups(values: Map<String, Any>): Set<String> =
    Config.groups(values[S.LISTEN_GROUPS.id()] as? String ?: "")

internal fun saveRenameTemplate(values: Map<String, Any>, template: Config.Template, creating: Boolean): Map<SettingKey<*>, Any> {
    val latest = renameTemplates(values)
    require(creating || latest.any { it.id() == template.id() }) { "模板已被移除" }
    return mapOf(S.TEMPLATES to Config.encodeTemplates(latest.filterNot { it.id() == template.id() } + template))
}
internal fun saveRenameRule(values: Map<String, Any>, rule: Config.Rule): Map<SettingKey<*>, Any> {
    require(rule.groupId() in renameGroups(values)) { "该群已不在监听名单" }
    require(rule.templateId().isEmpty() || renameTemplates(values).any { it.id() == rule.templateId() }) { "模板已被移除" }
    return mapOf(S.GROUP_RULES to Config.encodeRules(renameRules(values).filterNot { it.groupId() == rule.groupId() } + rule))
}
internal fun selectRenameGroups(values: Map<String, Any>, selected: Set<String>): Map<SettingKey<*>, Any> = mapOf(
    S.LISTEN_GROUPS to selected.joinToString("|"),
    S.GROUP_RULES to Config.encodeRules(renameRules(values).filter { it.groupId() in selected }),
)
internal fun deleteRenameGroups(values: Map<String, Any>, targets: Set<String>): Map<SettingKey<*>, Any> = mapOf(
    S.LISTEN_GROUPS to renameGroups(values).filterNot { it in targets }.joinToString("|"),
    S.GROUP_RULES to Config.encodeRules(renameRules(values).filterNot { it.groupId() in targets }),
)
internal fun deleteRenameTemplate(values: Map<String, Any>, target: String): Map<SettingKey<*>, Any> = mapOf(
    S.TEMPLATES to Config.encodeTemplates(renameTemplates(values).filterNot { it.id() == target }),
    S.GROUP_RULES to Config.encodeRules(renameRules(values).map { rule ->
        if (rule.templateId() == target) bindRenameRule(rule.groupId(), rule, "", rule.label()) else rule
    }),
)
internal fun bindRenameGroups(values: Map<String, Any>, targets: Set<String>, template: String,
                              labels: Map<String, String>): Map<SettingKey<*>, Any> {
    require(template.isEmpty() || renameTemplates(values).any { it.id() == template }) { "模板已被移除" }
    val listening = renameGroups(values)
    val rules = renameRules(values).associateBy { it.groupId() }.toMutableMap()
    for (id in targets.intersect(listening)) rules[id] = bindRenameRule(id, rules[id], template, labels[id].orEmpty())
    return mapOf(S.GROUP_RULES to Config.encodeRules(rules.values.toList()))
}
private fun bindRenameRule(id: String, old: Config.Rule?, template: String, label: String) =
    Config.Rule(id, old?.label()?.ifBlank { label } ?: label, template, old?.promptType() ?: "global",
        old?.bothOrder() ?: "text_first", old?.text(), old?.cardTitle(), old?.cardDesc())

internal data class RenameVariable(val token: String, val label: String)
internal val renameNoticeVariables = listOf(
    RenameVariable("%userName%", "微信昵称"), RenameVariable("%groupNickname%", "群内昵称"),
    RenameVariable("%oldGroupNickname%", "旧群昵称"), RenameVariable("%newGroupNickname%", "新群昵称"),
    RenameVariable("%userWxid%", "Wxid"), RenameVariable("%realNameTail%", "实名尾字"),
    RenameVariable("%gender%", "性别"), RenameVariable("%region%", "地区"),
    RenameVariable("%groupName%", "群名"), RenameVariable("%time%", "时间"),
)
internal val renameReplyVariables = renameNoticeVariables + listOf(
    RenameVariable("[AtWx=%userWxid%]", "@成员"), RenameVariable("[AtWx=]", "@其他人"),
)
