package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.AntiRecallSettings as Settings

/** Uses the surrounding Nice light/dark and dynamic Material 3 theme. */
@Composable
internal fun AntiRecallPage(model: SettingsModel) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("无视撤回", style = MaterialTheme.typography.headlineSmall)
        Text("适配微信 8.0.78（3180），保留他人撤回的消息。自己的主动撤回保持微信原行为。",
            style = MaterialTheme.typography.bodyMedium)
        RecallSwitch(model, Settings.ENABLED, "启用无视撤回", "独立生效，无需开启艾特扩展")
        RecallSwitch(model, Settings.NOTICE, "撤回提示", "在保留的原消息旁插入本地系统提示，不发送给对方")
        val saved = model.value(Settings.NOTICE_TEXT)
        var text by remember(saved) { mutableStateOf(saved) }
        val valid = Settings.NOTICE_TEXT.accepts(text)
        OutlinedTextField(value = text, onValueChange = { text = it.take(200) },
            modifier = Modifier.fillMaxWidth(), label = { Text("提示文字") },
            supportingText = { Text("1至200字，按填写内容原样显示") },
            singleLine = true, isError = !valid)
        TextButton(onClick = { model.update(Settings.NOTICE_TEXT, text) },
            enabled = valid && text != saved && !model.busy) { Text("保存提示文字") }
        Text("关闭后恢复处理新的撤回；已保留的消息及本地提示不会删除。无法恢复启用前已撤回的消息，也无法补回未下载或已清理的媒体文件。",
            style = MaterialTheme.typography.bodySmall)
        if (model.message.isNotEmpty()) Text(model.message, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun RecallSwitch(model: SettingsModel, key: SettingKey<Boolean>, title: String, description: String) {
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