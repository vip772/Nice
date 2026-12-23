package com.nice.mm.ui

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.GroupLeaveMonitorSettings as S
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal fun monitorTemplates(model: SettingsModel): List<JSONObject> = monitorArray(model.value(S.REPLY_TEMPLATES)).let { array ->
    (0 until array.length()).map(array::getJSONObject)
}
internal fun monitorBindings(model: SettingsModel): List<JSONObject> = monitorArray(model.value(S.REPLY_TEMPLATE_BINDINGS)).let { array ->
    (0 until array.length()).map(array::getJSONObject)
}
internal fun removeMonitorBinding(model: SettingsModel, groupId: String): Boolean =
    saveMonitorPatch(model, mapOf(S.REPLY_TEMPLATE_BINDINGS to JSONArray(monitorBindings(model).filterNot { it.optString("groupId") == groupId }).toString()))

@Composable
private fun MonitorDirectory(model: SettingsModel) {
    DisposableEffect(model) {
        model.loadPaymentContacts()
        onDispose { model.cancelPaymentContacts() }
    }
}
/** Parse each configuration graph once, not once for every visible group. */
@Composable
private fun monitorGroupSummaries(model: SettingsModel): Map<String, String> {
    val templates = model.value(S.REPLY_TEMPLATES)
    val bindings = model.value(S.REPLY_TEMPLATE_BINDINGS)
    return remember(templates, bindings) {
        val names = monitorTemplates(model).associate { it.optString("id") to it.optString("name") }
        monitorBindings(model).associate { binding ->
            binding.optString("groupId") to (names[binding.optString("templateId")]?.let { "模板：$it" } ?: "本群专属设置 / 继承全局")
        }
    }
}
@Composable
private fun MonitorSelectionRow(title: String, summary: String, checked: Boolean, enabled: Boolean, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(enabled = enabled, role = Role.Checkbox, onClick = toggle),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Checkbox(checked, onCheckedChange = null, enabled = enabled)
    }
}
@Composable
internal fun GroupLeaveGroups(model: SettingsModel, navigate: (String) -> Unit, modifier: Modifier) {
    MonitorDirectory(model)
    val encoded = model.value(S.LISTEN_GROUPS)
    val groups = remember(encoded) { monitorIds(encoded) }
    var query by rememberSaveable { mutableStateOf("") }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf(false) }
    val contacts = remember(model.paymentContactsVersion) { model.paymentContacts.associateBy { it.id } }
    val summaries = monitorGroupSummaries(model)
    val visible = remember(groups, query, contacts) { groups.filter { id ->
        query.isBlank() || id.contains(query.trim(), ignoreCase = true) || contacts[id]?.matchesSearch(query.trim()) == true
    } }
    val allSelected = visible.isNotEmpty() && visible.all { it in selected }
    Column(modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("监听群", style = MaterialTheme.typography.headlineSmall)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
            item { OutlinedTextField(query, { if (it.length <= 128) query = it }, Modifier.fillMaxWidth(),
                label = { Text("搜索监听群") }, supportingText = { Text("群名称 / 群聊备注 / 群号") }) }
            if (!deleting) item { MonitorSection("模板") {
                MonitorAction("回复模板管理", enabled = !model.busy) { navigate("${S.ROUTE}/templates") }
                HorizontalDivider()
                MonitorAction("批量套用模板", enabled = !model.busy) { navigate("${S.ROUTE}/batch") }
            } }
            item { Text("已监听群 · ${groups.size} 项", style = MaterialTheme.typography.labelLarge) }
            if (model.paymentContactsLoading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (model.paymentContactsError.isNotEmpty()) item { Text(model.paymentContactsError, color = MaterialTheme.colorScheme.error) }
            if (visible.isEmpty()) item { Text(if (groups.isEmpty()) "暂无监听群。点击底部“选择监听群”添加。" else "没有匹配结果") }
            items(visible, key = { it }) { id ->
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        val name = contacts[id]?.name ?: id
                        val summary = summaries[id] ?: "本群专属设置 / 继承全局"
                        if (deleting) MonitorSelectionRow(name, summary, id in selected, !model.busy) {
                            selected = ArrayList(if (id in selected) selected - id else (selected + id).distinct())
                        } else MonitorAction(name, summary, !model.busy) { navigate("${S.ROUTE}/group/${Uri.encode(id)}") }
                    }
                }
            }
        }
        MonitorBottomActions(if (deleting) "删除所选（${selected.count { it in groups }}）" else "选择监听群",
            primaryEnabled = !model.busy && (!deleting || selected.any { it in groups }),
            primary = { if (deleting) confirm = true else picker = true },
            middleText = if (deleting) { if (visible.isEmpty()) null else if (allSelected) "取消全选" else "全选" } else if (groups.isEmpty()) null else "批量删除",
            middle = { if (deleting) selected = ArrayList(if (allSelected) selected - visible.toSet() else (selected + visible).distinct()) else { deleting = true; selected = arrayListOf() } },
            secondaryText = if (deleting) "取消" else "返回", secondary = { if (deleting) { deleting = false; selected = arrayListOf() } else navigate(S.ROUTE) }, enabled = !model.busy)
    }
    if (picker) MonitorGroupPicker(model, "选择监听群", model.value(S.LISTEN_GROUPS),
        validSelection = { S.LISTEN_GROUPS.accepts(it) && monitorGroupUnion(model.configuration + (S.LISTEN_GROUPS.id() to it)).size <= 512 },
        dismiss = { picker = false }) { choices -> saveMonitorPatch(model, mapOf(S.LISTEN_GROUPS to choices.keys.joinToString("|"))) }
    if (confirm) NiceAlertDialog(purpose = DialogPurpose.Destructive, onDismissRequest = { confirm = false }, title = { Text("删除监听群") },
        text = { Text("将删除所选监听群、专属配置、模板绑定及本地邀请次数，此操作不可撤销。") },
        confirmButton = { NiceDialogButton(danger = true, onClick = {
            val ids = selected.filter { it in monitorIds(model.value(S.LISTEN_GROUPS)) }
            if (saveMonitorPatch(model, monitorDeleteGroups(model.configuration, ids))) { confirm = false; deleting = false; selected = arrayListOf() }
        }, enabled = !model.busy) { Text("删除所选") } }, dismissButton = { NiceDialogButton(secondary = true, onClick = { confirm = false }) { Text("取消") } })
}
@Composable
internal fun MonitorBottomActions(primaryText: String, primaryEnabled: Boolean, primary: () -> Unit,
    secondaryText: String = "返回", secondary: () -> Unit, middleText: String? = null, middle: () -> Unit = {}, enabled: Boolean = true) {
    HorizontalDivider()
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(primary, enabled = primaryEnabled, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text(primaryText) }
        if (middleText != null) TextButton(middle, enabled = enabled) { Text(middleText) }
        OutlinedButton(secondary, enabled = enabled, modifier = Modifier.heightIn(min = 52.dp)) { Text(secondaryText) }
    }
}
@Composable
internal fun GroupLeaveTemplates(model: SettingsModel, navigate: (String) -> Unit, modifier: Modifier) {
    val encoded = model.value(S.REPLY_TEMPLATES)
    val templates = remember(encoded) { monitorTemplates(model) }
    val rawBindings = model.value(S.REPLY_TEMPLATE_BINDINGS)
    val counts = remember(rawBindings) { monitorBindings(model).groupingBy { it.optString("templateId") }.eachCount() }
    Column(modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("回复模板", style = MaterialTheme.typography.headlineSmall)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
            item { Text("模板", style = MaterialTheme.typography.labelLarge) }
            if (templates.isEmpty()) item { Text("暂无模板。模板保存一整套进退群回复配置，再批量套用到监听群。") }
            items(templates, key = { it.getString("id") }) { item ->
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        MonitorAction(item.optString("name"),
                            "${if (item.optBoolean("enabled", true)) "已启用" else "已停用"} · 已绑定 ${counts[item.optString("id")] ?: 0} 个群", !model.busy) {
                            navigate("${S.ROUTE}/template/${Uri.encode(item.getString("id"))}")
                        }
                    }
                }
            }
        }
        MonitorBottomActions("新增模板", !model.busy, primary = {
            val id = "template-${UUID.randomUUID()}"
            val current = monitorArray(model.value(S.REPLY_TEMPLATES))
            current.put(newMonitorTemplate(id, "模板 ${current.length() + 1}", model.configuration))
            if (saveMonitorPatch(model, mapOf(S.REPLY_TEMPLATES to current.toString()))) navigate("${S.ROUTE}/template/${Uri.encode(id)}")
        }, secondary = { navigate("${S.ROUTE}/groups") }, enabled = !model.busy)
    }
}
@Composable
internal fun GroupLeaveBatchTemplates(model: SettingsModel, navigate: (String) -> Unit, modifier: Modifier) {
    MonitorDirectory(model)
    val rawTemplates = model.value(S.REPLY_TEMPLATES)
    val templates = remember(rawTemplates) { monitorTemplates(model) }
    val encodedGroups = model.value(S.LISTEN_GROUPS)
    val groups = remember(encodedGroups) { monitorIds(encodedGroups) }
    var template by rememberSaveable(rawTemplates) { mutableStateOf(templates.firstOrNull()?.optString("id").orEmpty()) }
    var selected by rememberSaveable(encodedGroups) { mutableStateOf(ArrayList(groups)) }
    var query by rememberSaveable { mutableStateOf("") }
    val contacts = remember(model.paymentContactsVersion) { model.paymentContacts.associateBy { it.id } }
    val summaries = monitorGroupSummaries(model)
    val visible = remember(groups, query, contacts) { groups.filter { query.isBlank() || it.contains(query.trim(), ignoreCase = true) || contacts[it]?.matchesSearch(query.trim()) == true } }
    val allSelected = visible.isNotEmpty() && visible.all { it in selected }
    val index = templates.indexOfFirst { it.optString("id") == template }
    Column(modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("批量套用模板", style = MaterialTheme.typography.headlineSmall)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
            item { MonitorSection("模板") {
                if (templates.isEmpty()) MonitorAction("暂无模板，先新增模板") { navigate("${S.ROUTE}/templates") }
                else PaymentChoiceRow("选择模板", index.coerceAtLeast(0), templates.map { it.optString("name") }, !model.busy) { template = templates[it].optString("id") }
            } }
            item { Text("监听群", style = MaterialTheme.typography.labelLarge) }
            item { OutlinedTextField(query, { if (it.length <= 128) query = it }, Modifier.fillMaxWidth(), label = { Text("搜索监听群") }) }
            if (model.paymentContactsLoading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (model.paymentContactsError.isNotEmpty()) item { Text(model.paymentContactsError, color = MaterialTheme.colorScheme.error) }
            if (visible.isEmpty()) item { Text(if (groups.isEmpty()) "暂无监听群，请先添加。" else "没有匹配结果") }
            items(visible, key = { it }) { group ->
                MonitorSelectionRow(contacts[group]?.name ?: group, summaries[group] ?: "本群专属设置 / 继承全局", group in selected, !model.busy) {
                    selected = ArrayList(if (group in selected) selected - group else (selected + group).distinct())
                }
            }
        }
        MonitorBottomActions("套用模板", !model.busy && index >= 0 && selected.any { it in groups }, primary = {
            val id = templates.getOrNull(index)?.optString("id")
            val choices = selected.filter { it in groups }.associateWith { contacts[it]?.name ?: it }
            if (id != null && choices.isNotEmpty() && saveMonitorPatch(model, mapOf(S.REPLY_TEMPLATE_BINDINGS to monitorBindGroups(model.configuration, choices, id)))) navigate("${S.ROUTE}/groups")
        }, middleText = if (visible.isEmpty()) null else if (allSelected) "取消全选" else "全选",
            middle = { selected = ArrayList(if (allSelected) selected - visible.toSet() else (selected + visible).distinct()) },
            secondary = { navigate("${S.ROUTE}/groups") }, enabled = !model.busy)
    }
}
