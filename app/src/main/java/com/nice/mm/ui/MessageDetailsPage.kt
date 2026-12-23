package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.MessageDetailsSettings as S

/** Nice Material 3 pages; original defaults, fields and position choices are preserved. */
@Composable
internal fun MessageDetailsPage(model: SettingsModel, section: String, navigate: (String) -> Unit) {
    when (section) {
        "" -> {
            Text("消息详情", style = MaterialTheme.typography.headlineSmall)
            FeatureSwitchCard("启用消息详情", model.value(S.ENABLED), !model.busy) { model.update(S.ENABLED, it) }
            PaymentSwitchRow("点击显详情", model.value(S.CLICK_SHOW), !model.busy) { model.update(S.CLICK_SHOW, it) }
            PaymentSwitchRow("内容格式化", model.value(S.FORMAT_CONTENT), !model.busy) { model.update(S.FORMAT_CONTENT, it) }
            MessageSection("显示颜色", "浅色与深色模式的背景和文字", "colors", navigate)
            MessageSection("文本格式", "内容模板、时间显示和自定义时间格式", "text", navigate)
            MessageSection("显示布局", "显示位置、边距、头像间距和字体大小", "layout", navigate)
            var reset by rememberSaveable { mutableStateOf(false) }
            OutlinedButton(onClick = { reset = true }, enabled = !model.busy, modifier = Modifier.fillMaxWidth()) { Text("恢复默认") }
            if (reset) NiceAlertDialog(purpose = DialogPurpose.Destructive, onDismissRequest = { reset = false }, title = { Text("恢复默认") },
                text = { Text("重置全部消息详情设置") }, confirmButton = {
                    NiceDialogButton(danger = true, onClick = { model.resetMessageDetails(); reset = false }) { Text("确定") }
                }, dismissButton = { NiceDialogButton(secondary = true, onClick = { reset = false }) { Text("取消") } })
        }
        "colors" -> {
            Text("显示颜色", style = MaterialTheme.typography.headlineSmall)
            MessageText(model, S.LIGHT_BG, "浅色背景", "#AARRGGBB 或 #RRGGBB", color = true)
            MessageText(model, S.LIGHT_TEXT, "浅色文字", "#AARRGGBB 或 #RRGGBB", color = true)
            MessageText(model, S.DARK_BG, "深色背景", "#AARRGGBB 或 #RRGGBB", color = true)
            MessageText(model, S.DARK_TEXT, "深色文字", "#AARRGGBB 或 #RRGGBB", color = true)
        }
        "text" -> {
            Text("文本格式", style = MaterialTheme.typography.headlineSmall)
            MessageText(model, S.FORMAT, "文本格式", "显示在消息旁的内容模板", variables = true)
            MessageChoice(model, S.TIME_FORMAT, "时间显示", listOf(
                "时分秒" to "HH:mm:ss", "时分" to "HH:mm", "月日 时分秒" to "MM-dd HH:mm:ss",
                "年月日 时分秒" to "yyyy-MM-dd HH:mm:ss", "完整日期" to "yyyy年MM月dd日 HH:mm:ss"))
            MessageText(model, S.TIME_FORMAT, "自定义时间格式", "例如 yyyy-MM-dd HH:mm:ss")
        }
        "layout" -> {
            Text("显示布局", style = MaterialTheme.typography.headlineSmall)
            MessageChoice(model, S.POSITION, "显示位置", listOf(
                "消息下方" to S.POSITION_MESSAGE_BOTTOM, "头像上方" to S.POSITION_AVATAR_ABOVE, "头像下方" to S.POSITION_AVATAR_BELOW))
            if (model.value(S.POSITION) == S.POSITION_MESSAGE_BOTTOM) {
                MessageNumber(model, S.LEFT_MARGIN, "左边距", "单位 dp，对方消息使用")
                MessageNumber(model, S.RIGHT_MARGIN, "右边距", "单位 dp，自己消息使用")
            } else MessageNumber(model, S.AVATAR_GAP, "与头像间距", "单位 dp，0–64")
            MessageNumber(model, S.TEXT_SIZE, "字体大小", "单位 sp")
        }
        else -> Text("该功能入口不可用")
    }
}

@Composable
private fun MessageSection(title: String, summary: String, section: String, navigate: (String) -> Unit) {
    OutlinedCard(onClick = { navigate(S.ROUTE + "/" + section) }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(summary, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun MessageChoice(model: SettingsModel, key: SettingKey<String>, title: String, options: List<Pair<String, String>>) {
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, enabled = !model.busy, modifier = Modifier.fillMaxWidth()) {
        Text("$title：${options.firstOrNull { it.second == model.value(key) }?.first ?: model.value(key)}")
    }
    if (open) NiceAlertDialog(purpose = DialogPurpose.Choose, onDismissRequest = { open = false }, title = { Text(title) }, text = {
        Column { options.forEach { (label, value) -> TextButton(onClick = { model.update(key, value); open = false }, modifier = Modifier.fillMaxWidth()) { Text(label) } } }
    }, confirmButton = { NiceDialogButton(secondary = true, onClick = { open = false }) { Text("取消") } })
}

@Composable
private fun MessageNumber(model: SettingsModel, key: SettingKey<Int>, title: String, hint: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    OutlinedButton(onClick = { draft = model.value(key).toString(); open = true }, enabled = !model.busy, modifier = Modifier.fillMaxWidth()) { Text("$title：${model.value(key)}") }
    if (open) NiceAlertDialog(purpose = DialogPurpose.Edit, onDismissRequest = { open = false }, title = { Text(title) }, text = {
        OutlinedTextField(draft, { draft = it.take(6) }, label = { Text(hint) }, singleLine = true)
    }, confirmButton = {
        val number = draft.toIntOrNull()
        NiceDialogButton(onClick = { if (number != null) model.update(key, number); open = false }, enabled = number != null && key.accepts(number) && !model.busy) { Text("确定") }
    }, dismissButton = { NiceDialogButton(secondary = true, onClick = { open = false }) { Text("取消") } })
}

@Composable
private fun MessageText(model: SettingsModel, key: SettingKey<String>, title: String, hint: String, color: Boolean = false, variables: Boolean = false) {
    var open by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    OutlinedCard(onClick = { if (!model.busy) { draft = model.value(key); open = true } }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(model.value(key), style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (open) NiceAlertDialog(purpose = DialogPurpose.Edit, onDismissRequest = { open = false }, title = { Text(title) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(draft, { draft = it.take(if (color) 9 else 8192) }, label = { Text(hint) }, modifier = Modifier.fillMaxWidth())
            if (variables) {
                Text("支持变量：time、relativeTime、type、appType、baseType、direction、talker、createTime、typeDec、typeHex、msgId、msgSvrId、atUserList、rawAtUserList、mentionedUsers", style = MaterialTheme.typography.bodySmall)
                Text("变量写法：" + "${'$'}{time} 或 ${'$'}time", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { draft = key.defaultValue() }) { Text("恢复默认") }
        }
    }, confirmButton = {
        val value = draft.ifBlank { key.defaultValue() }
        NiceDialogButton(onClick = { model.update(key, value); open = false }, enabled = key.accepts(value) && !model.busy) { Text("确定") }
    }, dismissButton = { NiceDialogButton(secondary = true, onClick = { open = false }) { Text("取消") } })
}
