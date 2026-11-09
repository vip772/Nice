package com.nice.mm.ui
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.AntiRecallSettings as Settings
@Composable
internal fun AntiRecallPage(model: SettingsModel) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("无视撤回", style = MaterialTheme.typography.headlineSmall)
        RecallSwitch(model, Settings.ENABLED, "启用无视撤回")
        RecallSwitch(model, Settings.KEEP_SELF, "保留自己撤回")
        RecallSwitch(model, Settings.NOTICE_MARKER, "撤回标记")
        RecallSwitch(model, Settings.NOTICE, "撤回提示")
        RecallInput(model, Settings.NOTICE_TEXT, "提示文字", 200)
        RecallInput(model, Settings.NOTICE_TIME_FORMAT, "时间格式", 64)
        if (model.message.isNotEmpty()) Text(model.message, style = MaterialTheme.typography.bodyMedium)
    }
}
@Composable
private fun RecallInput(model: SettingsModel, key: SettingKey<String>, title: String, limit: Int) {
    val saved = model.value(key)
    var text by remember(saved) { mutableStateOf(saved) }
    val valid = key.accepts(text)
    OutlinedTextField(value = text, onValueChange = { text = it.take(limit) },
        modifier = Modifier.fillMaxWidth(), label = { Text(title) }, singleLine = true, isError = !valid)
    if (key == Settings.NOTICE_TEXT) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(
                "姓名" to "{name}",
                "消息内容" to "{content}",
                "发送时间" to "{sendTime}",
                "撤回时间" to "{recallTime}"
            ).forEach { (label, token) ->
                TextButton(onClick = { text = (text + token).take(limit) }, enabled = !model.busy,
                    contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text(label, maxLines = 1, softWrap = false)
                }
            }
        }
    }
    TextButton(onClick = { model.update(key, text) }, enabled = valid && text != saved && !model.busy) {
        Text("保存$title")
    }
}
@Composable
private fun RecallSwitch(model: SettingsModel, key: SettingKey<Boolean>, title: String) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(checked = model.value(key), onCheckedChange = { model.update(key, it) }, enabled = !model.busy)
        }
    }
}
