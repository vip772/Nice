package com.nice.mm.ui

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.GroupRenameMonitorSettings as S
import com.nice.mm.core.grouprename.GroupRenameConfig as Config

/** Nice routes; IDs are encoded once and decoded only after matching the route prefix. */
internal object GroupRenameNavigation {
    const val GROUPS = "${S.ROUTE}/groups"
    const val NOTICE_GROUPS = "${S.ROUTE}/notice-groups"
    const val LISTEN_GROUPS = "${S.ROUTE}/listen-groups"
    const val TEMPLATES = "${S.ROUTE}/templates"
    const val BATCH = "${S.ROUTE}/batch"
    fun owns(route: String?) = route == S.ROUTE || route?.startsWith(S.ROUTE + "/") == true
    fun group(id: String) = "$GROUPS/${Uri.encode(id)}"
    fun template(id: String) = "$TEMPLATES/${Uri.encode(id)}"
    fun groupId(route: String) = route.takeIf { it.startsWith("$GROUPS/") }?.substringAfter("$GROUPS/")?.let(Uri::decode)
    fun templateId(route: String) = route.takeIf { it.startsWith("$TEMPLATES/") }?.substringAfter("$TEMPLATES/")?.let(Uri::decode)
    fun picker(route: String?) = route == NOTICE_GROUPS || route == LISTEN_GROUPS
    fun parent(route: String?): String? = when {
        !owns(route) -> null
        route == S.ROUTE -> Categories.GROUP.route
        route?.startsWith("$GROUPS/") == true -> GROUPS
        route?.startsWith("$TEMPLATES/") == true -> TEMPLATES
        else -> S.ROUTE
    }
}

@Composable
internal fun GroupRenameMonitorPage(model: SettingsModel, route: String, navigate: (String) -> Unit, modifier: Modifier = Modifier) {
    val editorEnabled = if (route == GroupRenameNavigation.NOTICE_GROUPS) {
        model.value(S.NOTICE_ENABLE)
    } else {
        model.value(S.SEND_ENABLE)
    }
    val pageRoute = if (editorEnabled) route else S.ROUTE
    if (GroupRenameNavigation.picker(pageRoute)) {
        GroupRenamePicker(model, pageRoute, navigate, modifier)
        return
    }
    val templates = remember(model.value(S.TEMPLATES)) { Config.templates(model.value(S.TEMPLATES)) }
    val rules = remember(model.value(S.GROUP_RULES)) { Config.rules(model.value(S.GROUP_RULES)) }
    val group = GroupRenameNavigation.groupId(pageRoute)
    val template = GroupRenameNavigation.templateId(pageRoute)
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            group != null && Config.isGroup(group) -> GroupRenameRuleEditor(model, group, rules, templates)
            template != null -> GroupRenameTemplateEditor(model, template, templates, navigate)
            pageRoute == GroupRenameNavigation.GROUPS -> GroupRenameGroups(model, rules, templates, navigate)
            pageRoute == GroupRenameNavigation.TEMPLATES -> GroupRenameTemplates(model, templates, rules, navigate)
            pageRoute == GroupRenameNavigation.BATCH -> GroupRenameBatch(model, templates, rules)
            pageRoute == S.ROUTE -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) { GroupRenameMain(model, navigate) }
            else -> Text("该配置入口不可用。")
        }
    }
}
@Composable
private fun GroupRenameMain(model: SettingsModel, navigate: (String) -> Unit) {
    Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
    FeatureSwitchCard(
        title = "插入改名系统消息",
        checked = model.value(S.NOTICE_ENABLE),
        enabled = !model.busy,
    ) { model.update(S.NOTICE_ENABLE, it) }
    if (model.value(S.NOTICE_ENABLE)) {
        GroupRenameSettingText(model, S.NOTICE_TEXT, "系统消息模板")
        GroupRenameChoice("系统消息适用群", model.value(S.NOTICE_SCOPE), listOf("all", "specific"), listOf("所有群", "指定群"), !model.busy) {
            model.update(S.NOTICE_SCOPE, it)
        }
        if (model.value(S.NOTICE_SCOPE) == "specific") RenameEntry("选择系统消息适用群", !model.busy) { navigate(GroupRenameNavigation.NOTICE_GROUPS) }
        GroupRenameSettingColor(model)
    }
    HorizontalDivider()
    FeatureSwitchCard(
        title = "发送改名提醒",
        checked = model.value(S.SEND_ENABLE),
        enabled = !model.busy,
    ) { model.update(S.SEND_ENABLE, it) }
    if (model.value(S.SEND_ENABLE)) {
        RenameEntry("选择监听群", !model.busy) { navigate(GroupRenameNavigation.LISTEN_GROUPS) }
        RenameEntry("监听群独立配置", !model.busy) { navigate(GroupRenameNavigation.GROUPS) }
        RenameEntry("改名模板", !model.busy) { navigate(GroupRenameNavigation.TEMPLATES) }
        RenameEntry("批量套用模板", !model.busy) { navigate(GroupRenameNavigation.BATCH) }
        RenameDelay(model.value(S.DELAY_SECONDS), !model.busy) { model.update(S.DELAY_SECONDS, it) }
        GroupRenameChoice("提醒类型", model.value(S.PROMPT_TYPE), promptValues, promptLabels, !model.busy) { model.update(S.PROMPT_TYPE, it) }
        if (model.value(S.PROMPT_TYPE) == "both") GroupRenameChoice("发送顺序", model.value(S.BOTH_ORDER), orderValues, orderLabels, !model.busy) { model.update(S.BOTH_ORDER, it) }
        GroupRenameSettingText(model, S.TEXT, "文本内容")
        GroupRenameSettingText(model, S.CARD_TITLE, "卡片标题")
        GroupRenameSettingText(model, S.CARD_DESC, "卡片描述")
    }
}
@Composable
private fun GroupRenameSettingColor(model: SettingsModel) {
    val saved = model.value(S.WXID_COLOR)
    var value by remember(saved) { mutableStateOf(saved) }
    GradientEditor(saved, S.WXID_COLOR.defaultValue(), "微信 ID 链接颜色", colorStops = 1, enabled = !model.busy) {
        model.update(S.WXID_COLOR, it)
    }
    OutlinedTextField(value, { if (it.length <= 9) value = it }, label = { Text("微信 ID 链接颜色") },
        supportingText = { Text("#RRGGBB 或 #AARRGGBB") }, isError = !S.WXID_COLOR.accepts(value),
        enabled = !model.busy, modifier = Modifier.fillMaxWidth(), singleLine = true)
    TextButton(onClick = { model.update(S.WXID_COLOR, value) },
        enabled = !model.busy && value != saved && S.WXID_COLOR.accepts(value)) { Text("应用链接颜色") }
}

@Composable
private fun GroupRenameSettingText(model: SettingsModel, key: SettingKey<String>, title: String) {
    val variables = if (key == S.NOTICE_TEXT) renameNoticeVariables else renameReplyVariables
    RenameDraftText(title, model.value(key), !model.busy, variables) {
        if (key.accepts(it)) model.update(key, it, deferred = true)
    }
}

internal val promptValues = listOf("text", "card", "both")
internal val promptLabels = listOf("文本", "网页卡片", "文本与卡片")
internal val orderValues = listOf("text_first", "card_first")
internal val orderLabels = listOf("先文本后卡片", "先卡片后文本")

@Composable
internal fun GroupRenameChoice(title: String, value: String, values: List<String>, labels: List<String>, enabled: Boolean, change: (String) -> Unit) {
    PaymentChoiceRow(title, values.indexOf(value), labels, enabled) { change(values[it]) }
}

@Composable
internal fun RenameEntry(title: String, enabled: Boolean = true, click: () -> Unit) {
    OutlinedCard(onClick = click, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text(title, Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun RenameDelay(value: Int, enabled: Boolean, change: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    val number = text.toIntOrNull()
    OutlinedTextField(text, {
        if (it.length <= 3 && it.all(Char::isDigit)) {
            text = it
            it.toIntOrNull()?.takeIf { parsed -> parsed in 0..600 }?.let(change)
        }
    }, label = { Text("延迟发送（0～600 秒）") }, enabled = enabled, singleLine = true,
        isError = number == null || number !in 0..600, modifier = Modifier.fillMaxWidth())
}

/** Group-only directory outside Page's scroll container; failed/offline loads never replace saved IDs. */
@Composable
internal fun GroupRenamePicker(model: SettingsModel, route: String, navigate: (String) -> Unit, modifier: Modifier) {
    val key = if (route == GroupRenameNavigation.NOTICE_GROUPS) S.NOTICE_GROUPS else S.LISTEN_GROUPS
    val original = model.value(key)
    var selected by rememberSaveable(route) { mutableStateOf(Config.groups(original).toList()) }
    var query by rememberSaveable(route) { mutableStateOf("") }
    DisposableEffect(model, route) {
        model.loadPaymentContacts()
        onDispose { model.cancelPaymentContacts() }
    }
    val rows = renameGroupRows(model, selected.toSet(), query)
    val encoded = selected.joinToString("|")
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (key == S.NOTICE_GROUPS) "系统消息适用群" else "监听群", style = MaterialTheme.typography.titleLarge)
        RenameDirectoryHeader(model, query) { query = it }
        Text("已选择 ${selected.size} 个群", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = {
                val ids = rows.map { it.id }
                selected = if (ids.all { it in selected }) selected - ids.toSet() else (selected + ids).distinct()
            }, enabled = !model.busy && rows.isNotEmpty()) { Text("全选／取消当前筛选") }
        }
        RenameGroupList(model, rows, selected.toSet(), Modifier.weight(1f)) { id -> selected = if (id in selected) selected - id else selected + id }
        if (!key.accepts(encoded)) Text("所选群超出配置容量，请减少选择。", color = MaterialTheme.colorScheme.error)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { navigate(S.ROUTE) }, Modifier.weight(1f)) { Text("取消") }
            Button(enabled = !model.busy && model.paymentContactsVerified && key.accepts(encoded), modifier = Modifier.weight(1f), onClick = {
                if (applyRenamePatch(model) {
                    if (key == S.LISTEN_GROUPS) selectRenameGroups(model.configuration, selected.toSet())
                    else mapOf(key to encoded)
                }) navigate(S.ROUTE)
            }) { Text("保存") }
        }
    }
}
