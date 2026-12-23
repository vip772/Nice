package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.GroupLeaveMonitorSettings as S
import org.json.JSONObject

/** Editors retain local drafts until Save; Back and cancelled dialogs never write a draft. */
@Composable
internal fun GroupLeaveGroupEditor(model: SettingsModel, groupId: String, navigate: (String) -> Unit, modifier: Modifier) {
    val target = remember(groupId) { MonitorReplyTarget(groupId, template = false) }
    var draft by rememberSaveable(groupId) { mutableStateOf(target.read(model.configuration).toString()) }
    var join by rememberSaveable(groupId) { mutableStateOf(groupId !in monitorIds(model.value(S.JOIN_DISABLED_GROUPS))) }
    var left by rememberSaveable(groupId) { mutableStateOf(groupId !in monitorIds(model.value(S.LEFT_DISABLED_GROUPS))) }
    var deleting by rememberSaveable(groupId) { mutableStateOf(false) }
    val name = model.paymentContacts.firstOrNull { it.id == groupId }?.name ?: groupId
    val bound = monitorBindings(model).firstOrNull { it.optString("groupId") == groupId }?.optString("templateId").orEmpty()
    val templates = monitorTemplates(model)
    val usingTemplate = templates.any { it.optString("id") == bound }
    Column(modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(name, style = MaterialTheme.typography.headlineSmall)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MonitorSection("模板") {
                PaymentChoiceRow("选择模板", (templates.indexOfFirst { it.optString("id") == bound } + 1).coerceAtLeast(0),
                    listOf("不使用模板，配置本群专属设置") + templates.map { it.optString("name") }, !model.busy) { index ->
                    val id = templates.getOrNull(index - 1)?.optString("id")
                    if (id == null) removeMonitorBinding(model, groupId)
                    else saveMonitorPatch(model, mapOf(S.REPLY_TEMPLATE_BINDINGS to monitorBindGroups(model.configuration, mapOf(groupId to name), id)))
                }
            }
            if (usingTemplate) MonitorSection("群号") { Text(groupId) }
            else {
                MonitorSection("事件") {
                    MonitorSwitchRow("进群回复", join, !model.busy) { join = it }
                    HorizontalDivider()
                    MonitorSwitchRow("退群回复", left, !model.busy) { left = it }
                }
                NestedReplyControls(model, target.identity, JSONObject(draft), false) { draft = it.toString() }
                MonitorSection("操作") {
                    MonitorAction("删除当前群", "移除监听、模板绑定和本群专属设置", !model.busy) { deleting = true }
                }
            }
        }
        if (usingTemplate) OutlinedButton(onClick = { navigate("${S.ROUTE}/groups") }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("返回") }
        else MonitorBottomActions("保存", !model.busy, primary = {
            saveMonitorPatch(model, monitorSaveReplyDraft(model.configuration, target, JSONObject(draft), join, left))
        }, secondary = { navigate("${S.ROUTE}/groups") }, enabled = !model.busy)
    }
    if (deleting) NiceAlertDialog(purpose = DialogPurpose.Destructive, onDismissRequest = { deleting = false }, title = { Text("删除当前群") },
        text = { Text("同时清理本地邀请次数，此操作不可撤销。") },
        confirmButton = { NiceDialogButton(danger = true, onClick = {
            if (saveMonitorPatch(model, monitorDeleteGroups(model.configuration, listOf(groupId)))) {
                deleting = false; navigate("${S.ROUTE}/groups")
            }
        }, enabled = !model.busy) { Text("删除") } }, dismissButton = { NiceDialogButton(secondary = true, onClick = { deleting = false }) { Text("取消") } })
}
@Composable
internal fun GroupLeaveTemplateEditor(model: SettingsModel, templateId: String, navigate: (String) -> Unit, modifier: Modifier) {
    val target = remember(templateId) { MonitorReplyTarget(templateId, template = true) }
    val original = target.read(model.configuration)
    if (original == null) { Text("模板已不存在。"); return }
    var draft by rememberSaveable(templateId) { mutableStateOf(original.toString()) }
    var deleting by rememberSaveable(templateId) { mutableStateOf(false) }
    val obj = JSONObject(draft)
    fun change(field: String, value: Any) { draft = JSONObject(draft).put(field, value).toString() }
    Column(modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("回复模板", style = MaterialTheme.typography.headlineSmall)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MonitorSection("模板") {
                MonitorTextInput("${target.identity}:name", obj.optString("name"), "模板名称", 4096, !model.busy,
                    "用于区分不同群回复配置") { change("name", it); true }
                MonitorSwitchRow("启用模板", obj.optBoolean("enabled", true), !model.busy) { change("enabled", it) }
            }
            MonitorSection("事件") {
                MonitorSwitchRow("进群回复", obj.optBoolean("joinEnabled", true), !model.busy) { change("joinEnabled", it) }
                HorizontalDivider()
                MonitorSwitchRow("退群回复", obj.optBoolean("leftEnabled", true), !model.busy) { change("leftEnabled", it) }
            }
            NestedReplyControls(model, target.identity, obj, true) { draft = it.toString() }
            MonitorSection("操作") { MonitorAction("删除模板", enabled = !model.busy) { deleting = true } }
        }
        MonitorBottomActions("保存", !model.busy, primary = {
            saveMonitorPatch(model, monitorSaveReplyDraft(model.configuration, target, JSONObject(draft)))
        }, secondary = { navigate("${S.ROUTE}/templates") }, enabled = !model.busy)
    }
    if (deleting) NiceAlertDialog(purpose = DialogPurpose.Destructive, onDismissRequest = { deleting = false }, title = { Text("删除模板") },
        text = { Text("将删除此模板并清理所有群绑定，此操作不可撤销。") },
        confirmButton = { NiceDialogButton(danger = true, onClick = {
            if (saveMonitorPatch(model, monitorDeleteTemplate(model.configuration, templateId))) { deleting = false; navigate("${S.ROUTE}/templates") }
        }, enabled = !model.busy) { Text("删除") } }, dismissButton = { NiceDialogButton(secondary = true, onClick = { deleting = false }) { Text("取消") } })
}
@Composable
private fun NestedReplyControls(model: SettingsModel, identity: String, obj: JSONObject, template: Boolean, change: (JSONObject) -> Unit) {
    var revision by rememberSaveable(identity) { mutableIntStateOf(0) }
    fun patch(values: Map<String, Any>) {
        val next = JSONObject(obj.toString())
        for ((field, value) in values) next.put(field, value)
        change(next)
    }
    MonitorSection("提示模板") {
        val types = listOf("global", "text", "card", "both")
        val prompt = obj.optString("promptType", "global")
        PaymentChoiceRow("提示设置", types.indexOf(prompt).coerceAtLeast(0), listOf("继承全局", "文本", "卡片", "文本+卡片"), !model.busy) { index ->
            val values = linkedMapOf<String, Any>("promptType" to types[index])
            if (types[index] != "global") {
                for ((field, key) in monitorReplyFields) if (!obj.has(field)) values[field] = model.value(key)
                if (!obj.has("bothOrder")) values["bothOrder"] = model.value(S.BOTH_ORDER)
            }
            patch(values)
        }
        if (prompt != "global") {
            if (prompt == "both") PaymentChoiceRow("文本+卡片顺序", if (obj.optString("bothOrder", model.value(S.BOTH_ORDER)) == "card_first") 1 else 0,
                listOf("先文本后卡片", "先卡片后文本"), !model.busy) { patch(mapOf("bothOrder" to if (it == 1) "card_first" else "text_first")) }
            key(identity, revision) {
                for ((field, setting) in monitorReplyFields.take(2)) NestedReplyText(model, identity, obj, field, model.value(setting)) { patch(mapOf(field to it)) }
                if (!template) {
                    MonitorAction("随机填充文本", "随机生成本群进群和退群文本", !model.busy) {
                        patch(mapOf("joinText" to groupRandomJoinTexts.random(), "leftText" to groupRandomLeftTexts.random())); revision++
                    }
                    MonitorAction("恢复全局文本", "用当前全局文本覆盖本群文本", !model.busy) {
                        patch(monitorReplyFields.take(2).associate { it.first to model.value(it.second) }); revision++
                    }
                }
                for ((field, setting) in monitorReplyFields.drop(2)) NestedReplyText(model, identity, obj, field, model.value(setting)) { patch(mapOf(field to it)) }
                if (!template) {
                    MonitorAction("随机填充卡片", "随机生成本群进群和退群卡片", !model.busy) {
                        patch(mapOf("joinCardTitle" to groupRandomJoinCardTitles.random(), "joinCardDesc" to groupRandomJoinCardDescs.random(),
                            "leftCardTitle" to groupRandomLeftCardTitles.random(), "leftCardDesc" to groupRandomLeftCardDescs.random())); revision++
                    }
                    MonitorAction("恢复全局卡片", "用当前全局卡片覆盖本群卡片", !model.busy) {
                        patch(monitorReplyFields.drop(2).associate { it.first to model.value(it.second) }); revision++
                    }
                }
            }
        }
    }
}
@Composable
private fun NestedReplyText(model: SettingsModel, identity: String, obj: JSONObject, field: String, inherited: String, save: (String) -> Unit) {
    HorizontalDivider()
    MonitorTextInput("$identity:$field", obj.optString(field, inherited), monitorReplyLabel(field), monitorReplyMax(field), !model.busy,
        if (field.endsWith("Text")) "多个模板用 || 分隔随机选择" else "支持变量",
        if (field.endsWith("Text")) 4 else if (field.endsWith("Desc")) 3 else 1, monitorReplyVariables) { save(it); true }
}
