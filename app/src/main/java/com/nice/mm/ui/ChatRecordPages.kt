package com.nice.mm.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.EditMessageSettings
import com.nice.mm.core.feature.InputHintSettings as S

/** Uses the shared Nice Page's scrolling and theme on both route levels. */
@Composable
internal fun InputHintPage(model: SettingsModel, route: String, navigate: (String) -> Unit) {
    val template = model.value(S.TEMPLATE)
    var editor by remember { mutableStateOf(TextFieldValue(template, TextRange(template.length))) }
    LaunchedEffect(template) {
        if (editor.text != template) editor = TextFieldValue(template, TextRange(template.length))
    }
    val variable = route.substringAfter(S.ROUTE + "/color/", "").toIntOrNull()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (variable != null && variable in S.VARIABLES.indices) S.LABELS[variable] + "颜色" else S.TITLE,
            style = MaterialTheme.typography.headlineSmall)
        if (variable != null && variable in S.VARIABLES.indices) {
            val start = S.COLORS[variable * 2]
            val end = S.COLORS[variable * 2 + 1]
            GradientEditor(value = model.value(start) + "," + model.value(end),
                defaultValue = S.DEFAULT_COLOR, title = "变量渐变色", colorStops = 2,
                enabled = !model.busy, collapseDuplicate = false) { value ->
                val parts = value.split(',').map { if (it.length == 7) "#FF" + it.drop(1) else it }.filter { it.matches(Regex("#[0-9a-fA-F]{8}")) }
                if (parts.isNotEmpty()) model.updateAll(mapOf(start to parts.first(), end to parts.last()))
            }
        } else {
            FeatureSwitchCard(S.TITLE, model.value(S.ENABLED), !model.busy) { model.update(S.ENABLED, it) }
            OutlinedTextField(value = editor,
                onValueChange = {
                    if (it.text.length <= S.MAX_TEMPLATE) {
                        editor = it
                        model.update(S.TEMPLATE, it.text, deferred = true)
                    }
                },
                label = { Text("提示模板") }, modifier = Modifier.fillMaxWidth(), enabled = !model.busy,
                supportingText = { Text("留空使用默认模板；仅替换输入框提示，不改变输入或发送内容。") })
            PaymentSwitchRow("真实发送统计", model.value(S.STATISTICS), !model.busy) { model.update(S.STATISTICS, it) }
            Text("统计当天自己发送的消息；关闭统计时变量显示为 0。", color = MaterialTheme.colorScheme.onSurfaceVariant)
            S.VARIABLES.forEachIndexed { index, name ->
                val token = "\${" + name + "}"
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(S.LABELS[index] + "  " + token,
                            modifier = Modifier.weight(1f).clickable(enabled = !model.busy) {
                                val selection = editor.selection
                                val updated = editor.text.replaceRange(selection.min, selection.max, token)
                                if (updated.length <= S.MAX_TEMPLATE) {
                                    editor = TextFieldValue(updated, TextRange(selection.min + token.length))
                                    model.update(S.TEMPLATE, updated, deferred = true)
                                }
                            }.padding(horizontal = 16.dp, vertical = 12.dp))
                        TextButton(onClick = { navigate(S.ROUTE + "/color/" + index) }, enabled = !model.busy) {
                            Text("颜色")
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EditMessagePage(model: SettingsModel) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(EditMessageSettings.TITLE, style = MaterialTheme.typography.headlineSmall)
        FeatureSwitchCard(EditMessageSettings.TITLE, model.value(EditMessageSettings.ENABLED), !model.busy) {
            model.update(EditMessageSettings.ENABLED, it)
        }

    }
}
