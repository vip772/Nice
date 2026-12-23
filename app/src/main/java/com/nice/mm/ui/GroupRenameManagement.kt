package com.nice.mm.ui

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
import com.nice.mm.contacts.PaymentContact
import com.nice.mm.core.feature.GroupRenameMonitorSettings as S
import com.nice.mm.core.grouprename.GroupRenameConfig as Config

@Composable
internal fun renameGroupRows(model: SettingsModel, selected: Set<String>, query: String): List<PaymentContact> =
    remember(model.paymentContactsVersion, selected, query) {
        val known = model.paymentContacts.filter { it.group }.associateBy { it.id }
        val all = selected.map { known[it] ?: PaymentContact(it, it) } + known.values.filter { it.id !in selected }
        val search = query.trim()
        all.filter { search.isEmpty() || it.id.contains(search, true) || it.name.contains(search, true) }
    }
@Composable
internal fun RenameDirectoryHeader(model: SettingsModel, query: String, change: (String) -> Unit) {
    OutlinedTextField(query, { change(it.take(128)) }, label = { Text("搜索群名称或群号") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    if (model.paymentContactsLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (model.paymentContactsStatus.isNotEmpty()) Text(model.paymentContactsStatus, style = MaterialTheme.typography.bodySmall)
    if (model.paymentContactsError.isNotEmpty()) Text(model.paymentContactsError, color = MaterialTheme.colorScheme.error)
    TextButton(onClick = { model.loadPaymentContacts(true) }, enabled = !model.paymentContactsLoading) { Text("刷新群列表") }
}
@Composable
internal fun RenameGroupList(model: SettingsModel, rows: List<PaymentContact>, selected: Set<String>, modifier: Modifier, toggle: (String) -> Unit) {
    LazyColumn(modifier.fillMaxWidth()) {
        items(rows, key = { it.id }) { contact ->
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(enabled = !model.busy, role = Role.Checkbox) { toggle(contact.id) },
                verticalAlignment = Alignment.CenterVertically) {
                PaymentContactAvatar(model, contact)
                Text(contact.name, Modifier.weight(1f).padding(end = 12.dp))
                Checkbox(contact.id in selected, null, enabled = !model.busy)
            }
        }
        if (rows.isEmpty()) item { Text("暂无匹配群", Modifier.padding(vertical = 16.dp)) }
    }
}
@Composable
internal fun ColumnScope.GroupRenameGroups(model: SettingsModel, rules: List<Config.Rule>, templates: List<Config.Template>, navigate: (String) -> Unit) {
    val groups = remember(model.value(S.LISTEN_GROUPS)) { Config.groups(model.value(S.LISTEN_GROUPS)) }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var deleting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    DisposableEffect(model) { model.loadPaymentContacts(); onDispose { model.cancelPaymentContacts() } }
    val ruleIndex = remember(rules) { rules.associateBy { it.groupId() } }
    val templateIndex = remember(templates) { templates.associateBy { it.id() } }
    val rows = renameGroupRows(model, groups, "").filter {
        it.id in groups && (query.isBlank() || it.id.contains(query, true) || it.name.contains(query, true) || ruleIndex[it.id]?.label().orEmpty().contains(query, true))
    }
    Text("监听群管理", style = MaterialTheme.typography.titleLarge)
    RenameDirectoryHeader(model, query) { query = it }
    TextButton(enabled = !model.busy && rows.isNotEmpty(), onClick = {
        val ids = rows.map { it.id }; selected = if (ids.all { it in selected }) selected - ids.toSet() else (selected + ids).distinct()
    }) { Text("全选／取消当前筛选") }
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(rows, key = { it.id }) { contact ->
            val rule = ruleIndex[contact.id]
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(contact.id in selected, enabled = !model.busy, onCheckedChange = {
                    selected = if (it) (selected + contact.id).distinct() else selected - contact.id
                })
                OutlinedCard(onClick = { navigate(GroupRenameNavigation.group(contact.id)) }, enabled = !model.busy, modifier = Modifier.weight(1f)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(rule?.label()?.ifBlank { contact.name } ?: contact.name)
                        Text(templateIndex[rule?.templateId()]?.name() ?: "全局／群独立配置", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        if (rows.isEmpty()) item { Text("暂无匹配监听群") }
    }
    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(enabled = !model.busy, onClick = { navigate(GroupRenameNavigation.LISTEN_GROUPS) }) { Text("选择监听群") }
        TextButton(enabled = !model.busy, onClick = { navigate(GroupRenameNavigation.BATCH) }) { Text("批量套用") }
        TextButton(enabled = !model.busy && selected.any { it in groups }, onClick = { deleting = true }) { Text("删除所选") }
    }
    if (deleting) NiceAlertDialog(purpose = DialogPurpose.Destructive, onDismissRequest = { deleting = false }, title = { Text("删除所选监听群？") },
        text = { Text("同时删除这些群的专属配置与模板绑定，保留系统消息指定群名单。") },
        confirmButton = { NiceDialogButton(danger = true, enabled = !model.busy, onClick = {
            if (applyRenamePatch(model) { deleteRenameGroups(model.configuration, selected.toSet()) }) { selected = emptyList(); deleting = false; error = "" }
            else error = "删除未保存，请重试。"
        }) { Text("删除") } }, dismissButton = { NiceDialogButton(secondary = true, onClick = { deleting = false }) { Text("取消") } })
}
@Composable
internal fun ColumnScope.GroupRenameTemplates(model: SettingsModel, templates: List<Config.Template>, rules: List<Config.Rule>, navigate: (String) -> Unit) {
    var deleting by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val counts = remember(rules) { rules.groupingBy { it.templateId() }.eachCount() }
    Text("改名模板", style = MaterialTheme.typography.titleLarge)
    OutlinedTextField(query, { query = it.take(128) }, singleLine = true, label = { Text("搜索模板") }, modifier = Modifier.fillMaxWidth())
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(templates.filter { it.name().contains(query, true) || it.id().contains(query, true) }, key = { it.id() }) { item ->
            Column {
                RenameEntry(item.name().ifBlank { item.id() } + if (item.enabled()) "" else "（已停用）", !model.busy) { navigate(GroupRenameNavigation.template(item.id())) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("已绑定 ${counts[item.id()] ?: 0} 个群", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(enabled = !model.busy, onClick = { deleting = item.id() }) { Text("删除") }
                }
            }
        }
        if (templates.isEmpty()) item { Text("暂无模板") }
    }
    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = !model.busy && templates.size < Config.MAX_TEMPLATES, onClick = { navigate(GroupRenameNavigation.template("new")) }) { Text("新增模板") }
        TextButton(enabled = !model.busy && templates.isNotEmpty(), onClick = { navigate(GroupRenameNavigation.BATCH) }) { Text("批量套用") }
    }
    deleting?.let { id -> NiceAlertDialog(purpose = DialogPurpose.Destructive, onDismissRequest = { deleting = null }, title = { Text("删除模板？") },
        text = { Text("同时解除该模板的群绑定，保留群独立配置与监听名单。") },
        confirmButton = { NiceDialogButton(danger = true, enabled = !model.busy, onClick = {
            if (applyRenamePatch(model) { deleteRenameTemplate(model.configuration, id) }) { deleting = null; error = "" }
            else error = "删除未保存，请重试。"
        }) { Text("删除") } }, dismissButton = { NiceDialogButton(secondary = true, onClick = { deleting = null }) { Text("取消") } }) }
}
@Composable
internal fun ColumnScope.GroupRenameBatch(model: SettingsModel, templates: List<Config.Template>, rules: List<Config.Rule>) {
    val groups = remember(model.value(S.LISTEN_GROUPS)) { Config.groups(model.value(S.LISTEN_GROUPS)) }
    var selected by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var template by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    DisposableEffect(model) { model.loadPaymentContacts(); onDispose { model.cancelPaymentContacts() } }
    val rows = renameGroupRows(model, groups, query).filter { it.id in groups }
    Text("批量套用改名模板", style = MaterialTheme.typography.titleLarge)
    GroupRenameChoice("选择模板", template, listOf("") + templates.map { it.id() }, listOf("解除模板绑定") + templates.map { it.name() }, !model.busy) { template = it }
    RenameDirectoryHeader(model, query) { query = it }
    TextButton(enabled = !model.busy && rows.isNotEmpty(), onClick = {
        val ids = rows.map { it.id }; selected = if (ids.all { it in selected }) selected - ids.toSet() else (selected + ids).distinct()
    }) { Text("全选／取消当前筛选") }
    RenameGroupList(model, rows, selected.toSet(), Modifier.weight(1f)) { selected = if (it in selected) selected - it else selected + it }
    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    Button(enabled = !model.busy && selected.any { it in groups }, onClick = {
        val labels = model.paymentContacts.associate { it.id to it.name }
        error = if (applyRenamePatch(model) { bindRenameGroups(model.configuration, selected.toSet(), template, labels) }) "" else "群或模板已移除，或配置超出容量。"
    }) { Text("套用模板（${selected.count { it in groups }} 个群）") }
}