package com.nice.mm.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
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
    OutlinedCard(onClick = { if (!model.busy) open = true }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(model.value(key), style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (!open) return
    val limit = if (color) 9 else 8192
    fun asDraft(text: String) = TextFieldValue(text, TextRange(if (variables) text.length else 0))
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(asDraft(model.value(key))) }
    NiceAlertDialog(purpose = DialogPurpose.Edit, onDismissRequest = { open = false }, title = { Text(title) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = draft, onValueChange = {
                draft = if (it.text.length <= limit) it else it.copy(text = it.text.take(limit))
            }, label = { Text(hint) }, modifier = Modifier.fillMaxWidth(), maxLines = if (variables) 4 else Int.MAX_VALUE)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (variables) {
                    Column(Modifier.weight(1f)) {
                        Text("点击变量插入", style = MaterialTheme.typography.titleSmall)
                        Text("也可手写 \${time} 或 \$time", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                TextButton(onClick = { draft = asDraft(key.defaultValue()) }) { Text("恢复默认") }
            }
            if (variables) {
                val room = limit - draft.text.length + draft.selection.length
                MessageFormatVariables(room, !model.busy) { token -> draft = draft.insertMessageToken(token) }
            }
        }
    }, confirmButton = {
        val value = draft.text.ifBlank { key.defaultValue() }
        NiceDialogButton(onClick = { model.update(key, value); open = false }, enabled = key.accepts(value) && !model.busy) { Text("确定") }
    }, dismissButton = { NiceDialogButton(secondary = true, onClick = { open = false }) { Text("取消") } })
}

private fun TextFieldValue.insertMessageToken(token: String): TextFieldValue {
    val next = text.replaceRange(selection.min, selection.max, token)
    if (!S.FORMAT.accepts(next)) return this
    return TextFieldValue(next, TextRange(selection.min + token.length))
}

private val messageFormatVariables = listOf(
    "\${time}" to "消息时间，按设置的时间格式显示",
    "\${relativeTime}" to "相对时间，如刚刚、5分钟前、昨天",
    "\${type}" to "消息类型，如文本、图片、语音",
    "\${appType}" to "应用消息的子类型编号，无子类型时留空",
    "\${baseType}" to "归一化后的基础消息类型编号",
    "\${direction}" to "收发方向：发出或收到",
    "\${talker}" to "当前会话的用户或群聊标识",
    "\${createTime}" to "消息创建时间戳（毫秒）",
    "\${typeDec}" to "原始消息类型编号（十进制）",
    "\${typeHex}" to "原始消息类型编号（十六进制）",
    "\${msgId}" to "消息在本机的 ID",
    "\${msgSvrId}" to "消息在服务器上的 ID",
    "\${atUserList}" to "被 @ 的用户列表，全体提醒显示为“@所有人”或“群公告全体”",
    "\${rawAtUserList}" to "被 @ 的用户原始列表，保留特殊标识",
    "\${mentionedUsers}" to "提醒摘要，如 @我、@所有人、@3人、群公告",
)

@Composable
private fun MessageFormatVariables(room: Int, enabled: Boolean, onInsert: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    if (messageFormatVariables.any { it.first.length > room }) {
        Text("还可插入 $room 个字符，放不下的变量已置灰", style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant)
    }
    Column(Modifier.fillMaxWidth().heightIn(max = 232.dp).verticalScroll(rememberScrollState())) {
        messageFormatVariables.forEach { (token, description) ->
            val canInsert = enabled && token.length <= room
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().clickable(enabled = canInsert, role = Role.Button,
                onClickLabel = "插入变量", onClick = { onInsert(token) })
                .heightIn(min = 56.dp).padding(horizontal = 4.dp, vertical = 8.dp)
                .alpha(if (canInsert) 1f else .38f), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(token, style = MaterialTheme.typography.titleSmall, color = colors.primary)
                    Text(description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                Icon(Icons.Outlined.Add, contentDescription = null, tint = colors.primary)
            }
        }
    }
}
