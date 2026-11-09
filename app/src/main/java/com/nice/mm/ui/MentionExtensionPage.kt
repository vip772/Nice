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
        MentionSwitch(model, Settings.ENABLED, "启用艾特扩展")
        MentionSwitch(model, Settings.ALL, "艾特全体")
        MentionInput(model, Settings.COMMAND, "触发指令")
        MentionSwitch(model, Settings.HIDDEN, "隐藏艾特")
        MentionSwitch(model, Settings.EMOJI, "表情艾特")
        MentionSwitch(model, Settings.HIGHLIGHT, "艾特高亮")
        GradientEditor(model, Settings.HIGHLIGHT_COLOR, "高亮渐变颜色")
        MentionSwitch(model, Settings.NOTICE, "艾特提醒")
        GradientEditor(model, Settings.NOTICE_COLOR, "提醒渐变颜色")
        MentionSwitch(model, Settings.AVATAR, "头像提醒")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("above" to "头像上方", "below" to "头像下方").forEach { (value, title) ->
                FilterChip(selected = model.value(Settings.POSITION) == value,
                    onClick = { model.update(Settings.POSITION, value) }, enabled = !model.busy,
                    label = { Text(title) })
            }
        }
        GradientEditor(model, Settings.AVATAR_COLOR, "头像提醒渐变颜色")
        if (model.message.isNotEmpty()) Text(model.message, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun MentionSwitch(model: SettingsModel, key: SettingKey<Boolean>, title: String) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            Switch(checked = model.value(key), onCheckedChange = { model.update(key, it) }, enabled = !model.busy)
        }
    }
}

@Composable
private fun MentionInput(model: SettingsModel, key: SettingKey<String>, title: String) {
    val saved = model.value(key)
    var text by remember(saved) { mutableStateOf(saved) }
    val valid = key.accepts(text)
    OutlinedTextField(value = text, onValueChange = { text = it.take(128) }, modifier = Modifier.fillMaxWidth(),
        label = { Text(title) }, singleLine = true, isError = !valid)
    TextButton(onClick = { model.update(key, text) }, enabled = valid && text != saved && !model.busy) {
        Text("保存$title")
    }
}
