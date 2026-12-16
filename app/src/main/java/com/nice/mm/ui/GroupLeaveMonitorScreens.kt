package com.nice.mm.ui

import android.net.Uri
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.GroupLeaveMonitorSettings as S

/** Each route owns one bounded viewport; management actions remain outside the scroll area. */
@Composable
internal fun GroupLeaveMonitorPage(model: SettingsModel, route: String, navigate: (String) -> Unit, modifier: Modifier = Modifier) {
    when (route) {
        "${S.ROUTE}/groups" -> GroupLeaveGroups(model, navigate, modifier)
        "${S.ROUTE}/templates" -> GroupLeaveTemplates(model, navigate, modifier)
        "${S.ROUTE}/batch" -> GroupLeaveBatchTemplates(model, navigate, modifier)
        else -> when {
            route.startsWith("${S.ROUTE}/group/") -> GroupLeaveGroupEditor(model, Uri.decode(route.substringAfter("${S.ROUTE}/group/")), navigate, modifier)
            route.startsWith("${S.ROUTE}/template/") -> GroupLeaveTemplateEditor(model, Uri.decode(route.substringAfter("${S.ROUTE}/template/")), navigate, modifier)
            else -> Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) { GroupLeaveMonitorHome(model, navigate) }
        }
    }
}
@Composable
private fun GroupLeaveMonitorHome(model: SettingsModel, navigate: (String) -> Unit) {
    Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
    Text("系统消息", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FeatureSwitchCard(
        title = "退群系统消息",
        checked = model.value(S.ENABLED),
        enabled = !model.busy,
        summary = "检测到成员退出后插入可点击资料页的系统消息",
    ) { model.update(S.ENABLED, it) }
    if (model.value(S.ENABLED)) MonitorText(model, S.LEAVE_NOTICE_TEXT, "退群系统消息模板", 32768,
        "wxid变量会生成可点击资料链接", 3, monitorLeaveVariables)
    FeatureSwitchCard(
        title = "邀请详情",
        checked = model.value(S.INVITE_DETAIL_ENABLE),
        enabled = !model.busy,
        summary = "检测到邀请进群后插入邀请者、被邀请者和累计邀请次数",
    ) { model.update(S.INVITE_DETAIL_ENABLE, it) }
    if (model.value(S.INVITE_DETAIL_ENABLE)) MonitorText(model, S.INVITE_NOTICE_TEXT, "邀请详情系统消息模板", 32768,
        "邀请者和被邀请者wxid会生成可点击资料链接", 4, monitorInviteVariables)
    if (model.value(S.ENABLED) || model.value(S.INVITE_DETAIL_ENABLE)) {
        MonitorSection("适用群聊") {
            PaymentChoiceRow("适用群聊", if (model.value(S.NOTICE_SCOPE) == "specific") 1 else 0,
                listOf("全部群聊", "指定群聊"), !model.busy) {
                model.update(S.NOTICE_SCOPE, if (it == 1) "specific" else "all")
            }
            if (model.value(S.NOTICE_SCOPE) == "specific") MonitorGroupListRow(model, S.NOTICE_GROUPS, "选择指定群聊")
        }
    }
    MonitorSection("资料链接样式") {
        MonitorWxidColor(model)
    }
    Text("进退群回复", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FeatureSwitchCard(
        title = "启用自动回复",
        checked = model.value(S.REPLY_ENABLE),
        enabled = !model.busy,
        summary = "只对下方监听群生效，默认关闭",
    ) { model.update(S.REPLY_ENABLE, it) }
    MonitorSection("回复设置") {
        HorizontalDivider()
        MonitorSwitchRow("进群回复", model.value(S.JOIN_REPLY_ENABLE), !model.busy, "检测到新成员进群后发送欢迎内容") { model.update(S.JOIN_REPLY_ENABLE, it) }
        HorizontalDivider()
        MonitorSwitchRow("退群回复", model.value(S.LEFT_REPLY_ENABLE), !model.busy, "检测到成员退群后发送退群内容") { model.update(S.LEFT_REPLY_ENABLE, it) }
        HorizontalDivider()
        MonitorAction("监听群与专属设置", "已选择 ${monitorIds(model.value(S.LISTEN_GROUPS)).size} 个群", !model.busy) { navigate("${S.ROUTE}/groups") }
        HorizontalDivider()
        MonitorAction("回复模板管理", "${monitorArray(model.value(S.REPLY_TEMPLATES)).length()} 个模板，进入后修改或删除", !model.busy) { navigate("${S.ROUTE}/templates") }
        HorizontalDivider()
        MonitorAction("批量套用模板", "先新增模板，再批量绑定监听群", !model.busy) { navigate("${S.ROUTE}/batch") }
        HorizontalDivider()
        MonitorDelay(model)
        HorizontalDivider()
        MonitorPromptChoices(model)
    }
    MonitorSection("文本模板") {
        MonitorText(model, S.JOIN_TEXT, "进群文本", 32768, "多个模板用 || 分隔随机选择", 4, monitorReplyVariables)
        HorizontalDivider()
        MonitorText(model, S.LEFT_TEXT, "退群文本", 32768, "多个模板用 || 分隔随机选择", 4, monitorReplyVariables)
    }
    MonitorSection("卡片模板") {
        for ((index, field) in monitorReplyFields.drop(2).withIndex()) {
            if (index > 0) HorizontalDivider()
            MonitorText(model, field.second, monitorReplyLabel(field.first), monitorReplyMax(field.first),
                "支持变量", if (field.first.endsWith("Desc")) 3 else 1, monitorReplyVariables)
        }
    }
}

@Composable
internal fun MonitorGroupListRow(model: SettingsModel, key: SettingKey<String>, title: String) {
    var show by rememberSaveable(key.id()) { mutableStateOf(false) }
    MonitorAction(title, "已选择 ${monitorIds(model.value(key)).size} 个群", !model.busy) { show = true }
    if (show) MonitorGroupPicker(model, title, model.value(key), validSelection = { selected ->
        key.accepts(selected) && monitorGroupUnion(model.configuration + (key.id() to selected)).size <= 512
    }, dismiss = { show = false }) { groups -> saveMonitorPatch(model, mapOf(key to groups.keys.joinToString("|"))) }
}

@Composable
private fun MonitorPromptChoices(model: SettingsModel) {
    PaymentChoiceRow("提示类型", listOf("text", "card", "both").indexOf(model.value(S.PROMPT_TYPE)).coerceAtLeast(0),
        listOf("文本", "卡片", "文本+卡片"), !model.busy) { model.update(S.PROMPT_TYPE, listOf("text", "card", "both")[it]) }
    if (model.value(S.PROMPT_TYPE) == "both") PaymentChoiceRow("文本+卡片顺序", if (model.value(S.BOTH_ORDER) == "card_first") 1 else 0,
        listOf("先文本后卡片", "先卡片后文本"), !model.busy) { model.update(S.BOTH_ORDER, if (it == 1) "card_first" else "text_first") }
}

@Composable
private fun MonitorWxidColor(model: SettingsModel) {
    val value = model.value(S.WXID_COLOR)
    GradientEditor(value, S.WXID_COLOR.defaultValue(), "wxid颜色", colorStops = 1, enabled = !model.busy) {
        model.update(S.WXID_COLOR, it)
    }
    MonitorTextInput(S.WXID_COLOR.id(), value, "#RRGGBB / #AARRGGBB", 9, !model.busy,
        valid = { it.matches(Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) }) {
        if (model.busy) false else { model.update(S.WXID_COLOR, it, deferred = true); true }
    }
    TextButton(onClick = { model.update(S.WXID_COLOR, S.WXID_COLOR.defaultValue()) }, enabled = !model.busy) { Text("重置") }
}
internal fun monitorReplyLabel(field: String): String = when (field) {
    "joinText" -> "进群文本"; "leftText" -> "退群文本"
    "joinCardTitle" -> "进群卡片标题"; "joinCardDesc" -> "进群卡片描述"
    "leftCardTitle" -> "退群卡片标题"; else -> "退群卡片描述"
}
internal fun monitorReplyMax(field: String): Int = when {
    field.endsWith("Title") -> 4096; field.endsWith("Desc") -> 8192; else -> 32768
}
