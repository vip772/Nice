package com.nice.mm.ui
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.ChatTimeStyleSettings as S
/** Both levels use the existing Nice Page; no nested vertical scroll or private theme. */
@Composable
internal fun ChatTimeStylePage(model: SettingsModel, formatPage: Boolean, navigate: (String) -> Unit) {
    val enabled = model.value(S.ENABLED)
    val editingFormat = formatPage && enabled
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (editingFormat) "时间格式" else S.TITLE, style = MaterialTheme.typography.headlineSmall)
        if (!editingFormat) {
            FeatureSwitchCard(S.TITLE, enabled, !model.busy) { model.update(S.ENABLED, it) }
        }
        if (!enabled) return@Column
        val mode = model.value(S.MODE)
        if (editingFormat) {
            OutlinedTextField(value = model.value(S.FORMAT),
                onValueChange = { model.update(S.FORMAT, it.take(256), deferred = true) },
                enabled = !model.busy, modifier = Modifier.fillMaxWidth(), label = { Text("时间格式") },
                supportingText = { Text("例如 yyyy-MM-dd HH:mm:ss；留空或格式无效时使用默认格式") })
        } else {
            val choices = listOf(S.MODE_ORIGINAL, S.MODE_CUSTOM, S.MODE_HIDDEN)
            PaymentChoiceRow("显示方式", choices.indexOf(mode).coerceAtLeast(0),
                listOf("微信原样", "自定义", "隐藏"), !model.busy) { index ->
                model.update(S.MODE, choices[index])
            }
            if (mode == S.MODE_CUSTOM) OutlinedCard(onClick = { navigate(S.ROUTE + "/format") },
                modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("时间格式", style = MaterialTheme.typography.titleMedium)
                    Text(model.value(S.FORMAT).ifBlank { S.DEFAULT_TIME_FORMAT },
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text("调整聊天记录中的微信原生时间，保留微信原有显示间隔。",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
