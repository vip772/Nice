package com.nice.mm.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.GroupRenameMonitorSettings as S
import com.nice.mm.core.grouprename.GroupRenameConfig as Config
import java.util.UUID

@Composable
internal fun ColumnScope.GroupRenameRuleEditor(model: SettingsModel, group: String, rules: List<Config.Rule>, templates: List<Config.Template>) {
    val original = rules.firstOrNull { it.groupId() == group }
    // Dirty drafts belong to stable IDs, not to unrelated configuration publications.
    var label by rememberSaveable(group) { mutableStateOf(original?.label().orEmpty()) }
    var template by rememberSaveable(group) { mutableStateOf(original?.templateId().orEmpty()) }
    var prompt by rememberSaveable(group) { mutableStateOf(original?.promptType() ?: "global") }
    var order by rememberSaveable(group) { mutableStateOf(original?.bothOrder() ?: "text_first") }
    var text by rememberSaveable(group) { mutableStateOf(original?.text()) }
    var title by rememberSaveable(group) { mutableStateOf(original?.cardTitle()) }
    var desc by rememberSaveable(group) { mutableStateOf(original?.cardDesc()) }
    var error by remember(group) { mutableStateOf("") }
    Text("群独立配置", style = MaterialTheme.typography.titleLarge)
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(group, style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(label, { if (it.length <= 512) label = it }, label = { Text("群备注") }, enabled = !model.busy, modifier = Modifier.fillMaxWidth())
        GroupRenameChoice("绑定模板", template, listOf("") + templates.map { it.id() }, listOf("不绑定，使用以下配置") + templates.map { it.name() }, !model.busy) { template = it }
        GroupRenameChoice("提醒类型", prompt, listOf("global") + promptValues, listOf("跟随全局") + promptLabels, !model.busy) { prompt = it }
        if (prompt == "both") GroupRenameChoice("发送顺序", order, orderValues, orderLabels, !model.busy) { order = it }
        RenameInheritedText("文本内容", text, model.value(S.TEXT), !model.busy) { text = it }
        RenameInheritedText("卡片标题", title, model.value(S.CARD_TITLE), !model.busy) { title = it }
        RenameInheritedText("卡片描述", desc, model.value(S.CARD_DESC), !model.busy) { desc = it }
    }
    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = !model.busy, onClick = {
            val saved = applyRenamePatch(model) { saveRenameRule(model.configuration, Config.Rule(group, label, template, prompt, order, text, title, desc)) }
            error = if (saved) "" else "群或模板已移除，或配置超出容量，未覆盖已有设置。"
        }) { Text("保存群配置") }
        TextButton(enabled = !model.busy && original != null, onClick = {
            if (applyRenamePatch(model) { mapOf(S.GROUP_RULES to Config.encodeRules(renameRules(model.configuration).filterNot { it.groupId() == group })) }) {
                label = ""; template = ""; prompt = "global"; order = "text_first"; text = null; title = null; desc = null
            }
        }) { Text("恢复全局配置") }
    }
}
@Composable
private fun RenameInheritedText(label: String, value: String?, global: String, enabled: Boolean, change: (String?) -> Unit) {
    PaymentSwitchRow("$label：跟随全局", value == null, enabled) { change(if (it) null else global) }
    if (value != null) RenameDraftText(label, value, enabled) { change(it) }
}
internal fun insertRenameVariable(value: TextFieldValue, token: String): TextFieldValue {
    val start = minOf(value.selection.start, value.selection.end).coerceIn(0, value.text.length)
    val end = maxOf(value.selection.start, value.selection.end).coerceIn(start, value.text.length)
    return TextFieldValue(value.text.replaceRange(start, end, token), TextRange(start + token.length))
}
@Composable
internal fun RenameDraftText(label: String, value: String, enabled: Boolean, variables: List<RenameVariable> = renameReplyVariables, change: (String) -> Unit) {
    var field by rememberSaveable(label, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(value)) }
    LaunchedEffect(value) { if (field.text != value) field = TextFieldValue(value, TextRange(value.length)) }
    fun accept(next: TextFieldValue) { if (enabled && next.text.length <= Config.MAX_TEXT) { field = next; change(next.text) } }
    OutlinedTextField(field, ::accept, label = { Text(label) }, enabled = enabled, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 6)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (variable in variables) AssistChip(enabled = enabled, onClick = { accept(insertRenameVariable(field, variable.token)) }, label = { Text(variable.label) })
    }
}
@Composable
internal fun ColumnScope.GroupRenameTemplateEditor(model: SettingsModel, id: String, templates: List<Config.Template>, navigate: (String) -> Unit) {
    val original = templates.firstOrNull { it.id() == id }
    if (id != "new" && original == null) { Text("该模板已被移除。"); return }
    val target = rememberSaveable(id) { if (id == "new") UUID.randomUUID().toString() else id }
    var name by rememberSaveable(id) { mutableStateOf(original?.name() ?: "新模板") }
    var enabled by rememberSaveable(id) { mutableStateOf(original?.enabled() ?: true) }
    var delay by rememberSaveable(id) { mutableStateOf(original?.delaySeconds() ?: model.value(S.DELAY_SECONDS)) }
    var prompt by rememberSaveable(id) { mutableStateOf(original?.promptType() ?: model.value(S.PROMPT_TYPE)) }
    var order by rememberSaveable(id) { mutableStateOf(original?.bothOrder() ?: model.value(S.BOTH_ORDER)) }
    var text by rememberSaveable(id) { mutableStateOf(original?.text() ?: model.value(S.TEXT)) }
    var title by rememberSaveable(id) { mutableStateOf(original?.cardTitle() ?: model.value(S.CARD_TITLE)) }
    var desc by rememberSaveable(id) { mutableStateOf(original?.cardDesc() ?: model.value(S.CARD_DESC)) }
    var error by remember(id) { mutableStateOf("") }
    Text(if (id == "new") "新增改名模板" else "编辑改名模板", style = MaterialTheme.typography.titleLarge)
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(name, { if (it.length <= 512) name = it }, label = { Text("模板名称") }, modifier = Modifier.fillMaxWidth(), enabled = !model.busy)
        PaymentSwitchRow("启用此模板", enabled, !model.busy) { enabled = it }
        RenameDelay(delay, !model.busy) { delay = it }
        GroupRenameChoice("提醒类型", prompt, promptValues, promptLabels, !model.busy) { prompt = it }
        if (prompt == "both") GroupRenameChoice("发送顺序", order, orderValues, orderLabels, !model.busy) { order = it }
        RenameDraftText("文本内容", text, !model.busy) { text = it }
        RenameDraftText("卡片标题", title, !model.busy) { title = it }
        RenameDraftText("卡片描述", desc, !model.busy) { desc = it }
    }
    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    Button(enabled = !model.busy && name.isNotBlank(), onClick = {
        if (applyRenamePatch(model) { saveRenameTemplate(model.configuration, Config.Template(target, name, enabled, delay, prompt, order, text, title, desc), id == "new") })
            navigate(GroupRenameNavigation.TEMPLATES)
        else error = "模板已移除或配置超出容量，未覆盖已有模板。"
    }) { Text("保存模板") }
}
internal inline fun applyRenamePatch(model: SettingsModel, patch: () -> Map<SettingKey<*>, Any>): Boolean {
    if (model.busy) return false
    return try { model.updateAll(patch()); true } catch (_: IllegalArgumentException) { false }
}