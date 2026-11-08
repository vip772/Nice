package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.MentionExtensionSettings as Settings

/** Uses the surrounding Nice theme, including dark mode and dynamic color. */
@Composable
internal fun MentionExtensionPage(model: SettingsModel) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("艾特扩展", style = MaterialTheme.typography.headlineSmall)
        Text("适配微信 8.0.78（3180）。关闭后停止处理新消息，已发送消息和已生成提醒保留。",
            style = MaterialTheme.typography.bodyMedium)
        MentionSwitch(model, Settings.ENABLED, "启用艾特扩展", "各子功能独立控制，默认关闭")
        MentionSwitch(model, Settings.ALL, "艾特全体", "输入指令后加空格和正文，最多499人，不含自己")
        MentionInput(model, Settings.COMMAND, "触发指令", "默认 #aa；1至64字，不含空白字符")
        MentionSwitch(model, Settings.HIDDEN, "隐藏艾特", "隐藏正文中的原生艾特文字，保留提醒名单")
        MentionSwitch(model, Settings.EMOJI, "表情艾特", "群聊发送表情时选择普通发送或艾特其他群成员（最多499人）")
        MentionSwitch(model, Settings.HIGHLIGHT, "艾特高亮", "为真实艾特文字着色，点击打开成员资料")
        MentionInput(model, Settings.HIGHLIGHT_COLOR, "高亮渐变颜色", "两个 #RRGGBB 或 #AARRGGBB，以英文逗号分隔")
        MentionSwitch(model, Settings.NOTICE, "艾特提醒", "收到艾特后，在对应消息下方生成本地提醒")
        MentionInput(model, Settings.NOTICE_COLOR, "提醒渐变颜色", "三个颜色，以英文逗号分隔")
        MentionSwitch(model, Settings.AVATAR, "头像提醒", "显示 @我、@所有人 或艾特人数")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("above" to "头像上方", "below" to "头像下方").forEach { (value, title) ->
                FilterChip(selected = model.value(Settings.POSITION) == value,
                    onClick = { model.update(Settings.POSITION, value) }, enabled = !model.busy,
                    label = { Text(title) })
            }
        }
        MentionInput(model, Settings.AVATAR_COLOR, "头像提醒渐变颜色", "三个颜色，以英文逗号分隔")
        if (model.message.isNotEmpty()) Text(model.message, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun MentionSwitch(model: SettingsModel, key: SettingKey<Boolean>, title: String, description: String) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = model.value(key), onCheckedChange = { model.update(key, it) }, enabled = !model.busy)
        }
    }
}

@Composable
private fun MentionInput(model: SettingsModel, key: SettingKey<String>, title: String, hint: String) {
    val saved = model.value(key)
    var text by remember(saved) { mutableStateOf(saved) }
    val valid = key.accepts(text)
    OutlinedTextField(value = text, onValueChange = { text = it.take(128) }, modifier = Modifier.fillMaxWidth(),
        label = { Text(title) }, supportingText = { Text(hint) }, singleLine = true, isError = !valid)
    TextButton(onClick = { model.update(key, text) }, enabled = valid && text != saved && !model.busy) {
        Text("保存$title")
    }
}
