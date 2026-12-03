package com.nice.mm.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey

/** Field drafts own their cursor; variable taps replace the selection, never append blindly. */
internal fun insertMonitorVariable(value: TextFieldValue, token: String): TextFieldValue {
    val left = minOf(value.selection.start, value.selection.end).coerceIn(0, value.text.length)
    val right = maxOf(value.selection.start, value.selection.end).coerceIn(left, value.text.length)
    return TextFieldValue(value.text.replaceRange(left, right, token), TextRange(left + token.length))
}

@Composable
internal fun MonitorSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
internal fun MonitorSwitchRow(title: String, checked: Boolean, enabled: Boolean,
                              summary: String = "", change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
        .clickable(enabled = enabled, role = Role.Switch) { change(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title)
            if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = null)
    }
}

@Composable
internal fun MonitorAction(title: String, summary: String = "", enabled: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title)
            if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun MonitorTextInput(identity: String, value: String, label: String, max: Int, enabled: Boolean,
                              summary: String = "", minLines: Int = 1, variables: List<MonitorVariable> = emptyList(),
                              valid: (String) -> Boolean = { true }, save: (String) -> Boolean) {
    var draft by rememberSaveable(identity, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    var dirty by rememberSaveable(identity) { mutableStateOf(false) }
    LaunchedEffect(value) {
        if (draft.text == value) dirty = false
        else if (!dirty) draft = TextFieldValue(value, TextRange(value.length))
    }
    fun accept(next: TextFieldValue) {
        if (!enabled || next.text.length > max || '\u0000' in next.text) return
        draft = next
        dirty = next.text != value
        if (valid(next.text)) save(next.text)
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(value = draft, onValueChange = ::accept, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            enabled = enabled, minLines = minLines, maxLines = maxOf(minLines, 6), isError = !valid(draft.text),
            supportingText = if (!valid(draft.text)) ({ Text("当前输入无效，未保存。") }) else null)
        if (variables.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (variable in variables) AssistChip(enabled = enabled, onClick = { accept(insertMonitorVariable(draft, variable.token)) },
                label = { Text(variable.label) })
        }
        if (dirty && valid(draft.text)) TextButton(onClick = { save(draft.text) }, enabled = enabled) { Text("重试保存") }
    }
}

@Composable
internal fun MonitorText(model: SettingsModel, key: SettingKey<String>, label: String, max: Int, summary: String = "",
                         minLines: Int = 1, variables: List<MonitorVariable> = emptyList()) {
    MonitorTextInput(key.id(), model.value(key), label, max, !model.busy, summary, minLines, variables) {
        if (model.busy || !key.accepts(it)) false else { model.update(key, it, deferred = true); true }
    }
}

@Composable
internal fun MonitorDelay(model: SettingsModel) {
    val key = com.nice.mm.core.feature.GroupLeaveMonitorSettings.DELAY_SECONDS
    MonitorTextInput(key.id(), model.value(key).toString(), "整体延迟", 3, !model.busy, "单位秒，0-600",
        valid = { it.toIntOrNull()?.let { number -> number in 0..600 } == true }) {
        val number = it.toIntOrNull()
        if (model.busy || number == null || !key.accepts(number)) false
        else { model.update(key, number, deferred = true); true }
    }
}
