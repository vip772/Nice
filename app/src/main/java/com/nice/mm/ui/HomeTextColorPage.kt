package com.nice.mm.ui
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.HomeTextColorSettings as S

/** Nice theme and colour editor; empty settings continue to mean the native WeChat colour. */
@Composable
internal fun HomeTextColorPage(model: SettingsModel) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
        FeatureSwitchCard(S.TITLE, model.value(S.ENABLED), !model.busy) { model.update(S.ENABLED, it) }
        Text("设置微信、通讯录、发现和我的标题与副标题颜色，支持单色和水平双色渐变。留空时跟随微信。",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        listOf(S.TITLE_COLOR to "标题颜色", S.SUBTITLE_COLOR to "副标题颜色").forEach { (key, title) ->
            val value = model.value(key)
            Text(if (value.isEmpty()) "$title：跟随微信" else title,
                style = MaterialTheme.typography.titleMedium)
            GradientEditor(value = value.ifEmpty { "#FF000000" }, defaultValue = "#FF000000",
                title = title, colorStops = 2, enabled = !model.busy, collapseDuplicate = false,
                onRestoreDefault = { model.update(key, "") }) {
                model.update(key, S.cleanColorSpec(it))
            }
            TextButton(onClick = { model.update(key, "") }, enabled = !model.busy && value.isNotEmpty()) {
                Text("恢复微信原色")
            }
        }
    }
}
