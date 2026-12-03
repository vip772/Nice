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
import java.util.UUID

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
            val checked = contact.id in selected
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(enabled = !model.busy, role = Role.Checkbox) { toggle(contact.id) },
                verticalAlignment = Alignment.CenterVertically) {
                PaymentContactAvatar(model, contact)
                Text(contact.name, Modifier.weight(1f).padding(end = 12.dp))
                Checkbox(checked, { toggle(contact.id) }, enabled = !model.busy)
            }
        }
        if (rows.isEmpty()) item { Text("暂无匹配群", Modifier.padding(vertical = 16.dp)) }
    }
}

@Composable
internal fun GroupRenameGroups(model: SettingsModel, rules: List<Config.Rule>, templates: List<Config.Template>, navigate: (String) -> Unit) {
    val groups = remember(model.value(S.LISTEN_GROUPS)) { Config.groups(model.value(S.LISTEN_GROUPS)) }
    var query by rememberSaveable { mutableStateOf("") }
    DisposableEffect(model) {
        model.loadPaymentContacts()
        onDispose { model.cancelPaymentContacts() }
    }
    Text("监听群独立配置", style = MaterialTheme.typography.headlineSmall)
    RenameEntry("选择监听群", !model.busy) { navigate(GroupRenameNavigation.LISTEN_GROUPS) }
    RenameDirectoryHeader(model, query) { query = it }
    val labels = remember(model.paymentContactsVersion) { model.paymentContacts.associate { it.id to it.name } }
    val rows = groups.filter { it.contains(query, true) || labels[it].orEmpty().contains(query, true) }
    LazyColumn(Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 420.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(rows, key = { it }) { id ->
            val rule = rules.firstOrNull { it.groupId() == id }
            OutlinedCard(onClick = { navigate(GroupRenameNavigation.group(id)) }, Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(labels[id] ?: rule?.label()?.ifBlank { id } ?: id, style = MaterialTheme.typography.titleMedium)
                    Text(templates.firstOrNull { it.id() == rule?.templateId() }?.name() ?: "全局／群独立配置", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (rows.isEmpty()) item { Text("暂无监听群，请先选择监听群。") }
    }
}

@Composable
internal fun GroupRenameRuleEditor(model: SettingsModel, group: String, rules: List<Config.Rule>, templates: List<Config.Template>) {
    val original = rules.firstOrNull { it.groupId() == group }
    var label by remember(group, original) { mutableStateOf(original?.label().orEmpty()) }
    var template by remember(group, original) { mutableStateOf(original?.templateId().orEmpty()) }
    var prompt by remember(group, original) { mutableStateOf(original?.promptType() ?: "global") }
    var order by remember(group, original) { mutableStateOf(original?.bothOrder() ?: "text_first") }
    var text by remember(group, original) { mutableStateOf(original?.text()) }
    var title by remember(group, original) { mutableStateOf(original?.cardTitle()) }
    var desc by remember(group, original) { mutableStateOf(original?.cardDesc()) }
    var error by remember(group) { mutableStateOf("") }
    Text("群独立配置", style = MaterialTheme.typography.headlineSmall)
    Text(group, style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(label, { if (it.length <= 512) label = it }, label = { Text("群备注") }, enabled = !model.busy, modifier = Modifier.fillMaxWidth())
    val ids = listOf("") + templates.map { it.id() }
    GroupRenameChoice("绑定模板", template, ids, listOf("不绑定，使用以下配置") + templates.map { it.name() }, !model.busy) { template = it }
    Text("绑定模板优先于群独立配置；停用已绑定模板会停止该群发送提醒。", style = MaterialTheme.typography.bodySmall)
    GroupRenameChoice("提醒类型", prompt, listOf("global") + promptValues, listOf("跟随全局") + promptLabels, !model.busy) { prompt = it }
    if (prompt == "both") GroupRenameChoice("发送顺序", order, orderValues, orderLabels, !model.busy) { order = it }
    RenameInheritedText("文本内容", text, model.value(S.TEXT), !model.busy) { text = it }
    RenameInheritedText("卡片标题", title, model.value(S.CARD_TITLE), !model.busy) { title = it }
    RenameInheritedText("卡片描述", desc, model.value(S.CARD_DESC), !model.busy) { desc = it }
    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    Button(onClick = {
        val item = Config.Rule(group, label, template, prompt, order, text, title, desc)
        try {
            val latest = Config.rules(model.value(S.GROUP_RULES))
            model.update(S.GROUP_RULES, Config.encodeRules(latest.filterNot { it.groupId() == group } + item))
            error = ""
        } catch (_: IllegalArgumentException) { error = "群配置超出容量，未替换已有配置。" }
    }, enabled = !model.busy) { Text("保存群配置") }
    TextButton(onClick = {
        model.update(S.GROUP_RULES, Config.encodeRules(Config.rules(model.value(S.GROUP_RULES)).filterNot { it.groupId() == group }))
    }, enabled = !model.busy && original != null) { Text("恢复该群全局配置") }
    RenameVariables()
}

@Composable
private fun RenameInheritedText(label: String, value: String?, global: String, enabled: Boolean, change: (String?) -> Unit) {
    PaymentSwitchRow("$label：跟随全局", value == null, enabled) { change(if (it) null else global) }
    if (value != null) RenameDraftText(label, value, enabled) { change(it) }
}

@Composable
internal fun RenameDraftText(label: String, value: String, enabled: Boolean, change: (String) -> Unit) {
    OutlinedTextField(value, { if (it.length <= Config.MAX_TEXT) change(it) }, label = { Text(label) },
        enabled = enabled, modifier = Modifier.fillMaxWidth(), minLines = 2)
}

@Composable
internal fun GroupRenameTemplates(model: SettingsModel, templates: List<Config.Template>, rules: List<Config.Rule>, navigate: (String) -> Unit) {
    var deleting by remember { mutableStateOf<String?>(null) }
    Text("改名模板", style = MaterialTheme.typography.headlineSmall)
    RenameEntry("新增模板", !model.busy && templates.size < Config.MAX_TEMPLATES) { navigate(GroupRenameNavigation.template("new")) }
    for (item in templates) {
        RenameEntry(item.name().ifBlank { item.id() } + if (item.enabled()) "" else "（已停用）", !model.busy) { navigate(GroupRenameNavigation.template(item.id())) }
        TextButton(onClick = { deleting = item.id() }, enabled = !model.busy) { Text("删除模板") }
    }
    if (templates.isEmpty()) Text("暂无模板。新增后可为一个或多个监听群绑定。")
    if (deleting != null) AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除模板？") },
        text = { Text("同时解除该模板的群绑定，保留群独立配置与监听群名单。") },
        confirmButton = { TextButton(enabled = !model.busy, onClick = {
            val id = deleting
            model.updateAll(mapOf(S.TEMPLATES to Config.encodeTemplates(templates.filterNot { it.id() == id }),
                S.GROUP_RULES to Config.encodeRules(rules.map { if (it.templateId() == id) Config.Rule(it.groupId(), it.label(), "", it.promptType(), it.bothOrder(), it.text(), it.cardTitle(), it.cardDesc()) else it })))
            deleting = null
        }) { Text("删除") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } })
}

@Composable
internal fun GroupRenameTemplateEditor(model: SettingsModel, id: String, templates: List<Config.Template>, navigate: (String) -> Unit) {
    val original = templates.firstOrNull { it.id() == id }
    if (id != "new" && original == null) { Text("该模板已被移除。"); return }
    val target = remember(id) { if (id == "new") UUID.randomUUID().toString() else id }
    var name by remember(id, original) { mutableStateOf(original?.name() ?: "新模板") }
    var enabled by remember(id, original) { mutableStateOf(original?.enabled() ?: true) }
    var delay by remember(id, original) { mutableStateOf(original?.delaySeconds() ?: model.value(S.DELAY_SECONDS)) }
    var prompt by remember(id, original) { mutableStateOf(original?.promptType() ?: model.value(S.PROMPT_TYPE)) }
    var order by remember(id, original) { mutableStateOf(original?.bothOrder() ?: model.value(S.BOTH_ORDER)) }
    var text by remember(id, original) { mutableStateOf(original?.text() ?: model.value(S.TEXT)) }
    var title by remember(id, original) { mutableStateOf(original?.cardTitle() ?: model.value(S.CARD_TITLE)) }
    var desc by remember(id, original) { mutableStateOf(original?.cardDesc() ?: model.value(S.CARD_DESC)) }
    var error by remember(id) { mutableStateOf("") }
    Text(if (id == "new") "新增改名模板" else "编辑改名模板", style = MaterialTheme.typography.headlineSmall)
    OutlinedTextField(name, { if (it.length <= 512) name = it }, label = { Text("模板名称") }, modifier = Modifier.fillMaxWidth(), enabled = !model.busy)
    PaymentSwitchRow("启用此模板", enabled, !model.busy) { enabled = it }
    RenameDelay(delay, !model.busy) { delay = it }
    GroupRenameChoice("提醒类型", prompt, promptValues, promptLabels, !model.busy) { prompt = it }
    if (prompt == "both") GroupRenameChoice("发送顺序", order, orderValues, orderLabels, !model.busy) { order = it }
    RenameDraftText("文本内容", text, !model.busy) { text = it }
    RenameDraftText("卡片标题", title, !model.busy) { title = it }
    RenameDraftText("卡片描述", desc, !model.busy) { desc = it }
    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    Button(onClick = {
        try {
            val item = Config.Template(target, name, enabled, delay, prompt, order, text, title, desc)
            model.update(S.TEMPLATES, Config.encodeTemplates(templates.filterNot { it.id() == target } + item))
            navigate(GroupRenameNavigation.TEMPLATES)
        } catch (_: IllegalArgumentException) { error = "模板超出配置容量，未替换已有模板。" }
    }, enabled = !model.busy && name.isNotBlank()) { Text("保存模板") }
    RenameVariables()
}

@Composable
internal fun GroupRenameBatch(model: SettingsModel, templates: List<Config.Template>, rules: List<Config.Rule>) {
    val groups = remember(model.value(S.LISTEN_GROUPS)) { Config.groups(model.value(S.LISTEN_GROUPS)) }
    var selected by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var template by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    DisposableEffect(model) { model.loadPaymentContacts(); onDispose { model.cancelPaymentContacts() } }
    val rows = renameGroupRows(model, groups, query).filter { it.id in groups }
    Text("批量套用改名模板", style = MaterialTheme.typography.headlineSmall)
    if (templates.isEmpty()) { Text("请先创建模板。"); return }
    GroupRenameChoice("选择模板", template, templates.map { it.id() }, templates.map { it.name() }, !model.busy) { template = it }
    RenameDirectoryHeader(model, query) { query = it }
    TextButton(onClick = {
        val ids = rows.map { it.id }
        selected = if (ids.all { it in selected }) selected - ids.toSet() else (selected + ids).distinct()
    }, enabled = !model.busy && rows.isNotEmpty()) { Text("全选／取消当前筛选") }
    RenameGroupList(model, rows, selected.toSet(), Modifier.height(360.dp)) { selected = if (it in selected) selected - it else selected + it }
    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    Button(enabled = !model.busy && template in templates.map { it.id() } && selected.any { it in groups }, onClick = {
        try {
            val labels = rows.associate { it.id to it.name }
            val next = rules.associateBy { it.groupId() }.toMutableMap()
            for (id in selected.filter { it in groups }) {
                val old = next[id]
                next[id] = Config.Rule(id, labels[id] ?: old?.label().orEmpty(), template, old?.promptType() ?: "global",
                    old?.bothOrder() ?: "text_first", old?.text(), old?.cardTitle(), old?.cardDesc())
            }
            model.update(S.GROUP_RULES, Config.encodeRules(next.values.toList()))
            error = ""
        } catch (_: IllegalArgumentException) { error = "批量配置超出容量，未替换已有配置。" }
    }) { Text("套用模板（${selected.count { it in groups }} 个群）") }
}
