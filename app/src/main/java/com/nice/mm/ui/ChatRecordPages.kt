package com.nice.mm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.EditMessageSettings
import com.nice.mm.core.feature.InputHintSettings as S

/** Uses the shared Nice Page's scrolling and theme on both route levels. */
@Composable
internal fun InputHintPage(model: SettingsModel, route: String, navigate: (String) -> Unit) {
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
            PaymentSwitchRow(S.TITLE, model.value(S.ENABLED), !model.busy) { model.update(S.ENABLED, it) }
            OutlinedTextField(value = model.value(S.TEMPLATE),
                onValueChange = { model.update(S.TEMPLATE, it.take(S.MAX_TEMPLATE), deferred = true) },
                label = { Text("提示模板") }, modifier = Modifier.fillMaxWidth(), enabled = !model.busy,
                supportingText = { Text("留空使用默认模板；仅替换输入框提示，不改变输入或发送内容。") })
            PaymentSwitchRow("真实发送统计", model.value(S.STATISTICS), !model.busy) { model.update(S.STATISTICS, it) }
            Text("统计当天自己发送的消息；关闭统计时变量显示为 0。", color = MaterialTheme.colorScheme.onSurfaceVariant)
            S.VARIABLES.forEachIndexed { index, name ->
                OutlinedCard(onClick = { navigate(S.ROUTE + "/color/" + index) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(S.LABELS[index], style = MaterialTheme.typography.titleMedium)
                        Text("\${" + name + "}", color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        PaymentSwitchRow(EditMessageSettings.TITLE, model.value(EditMessageSettings.ENABLED), !model.busy) {
            model.update(EditMessageSettings.ENABLED, it)
        }
        Text("长按文本、引用或转账消息，选择“修改”；支持恢复首次修改前的原文。",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("只修改本机聊天记录和本地展示，不改变对方记录、真实转账金额或支付状态。原文备份保存在微信私有目录，不随 Nice 设置导出。",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
