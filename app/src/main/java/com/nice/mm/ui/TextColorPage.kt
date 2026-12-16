package com.nice.mm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.MessageTextColorSettings as S
import com.nice.mm.core.feature.HomeTextColorSettings as H

/** Second/third levels share Nice's Page, Material3 theme and existing two-stop colour editor. */
@Composable
internal fun TextColorPage(model: SettingsModel, messagePage: Boolean, navigate: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (messagePage) S.TITLE else S.GROUP_TITLE, style = MaterialTheme.typography.headlineSmall)
        if (!messagePage) {
            FeatureSwitchNavigationCard(
                title = com.nice.mm.core.feature.MessageBubbleSettings.TITLE,
                checked = model.value(com.nice.mm.core.feature.MessageBubbleSettings.ENABLED),
                enabled = !model.busy,
                summary = "消息气泡设置",
                onNavigate = { navigate(com.nice.mm.core.feature.MessageBubbleSettings.ROUTE) },
            ) { model.update(com.nice.mm.core.feature.MessageBubbleSettings.ENABLED, it) }
            FeatureSwitchNavigationCard(
                title = S.TITLE,
                checked = model.value(S.ENABLED),
                enabled = !model.busy,
                summary = "消息文本颜色设置",
                onNavigate = { navigate(S.ROUTE) },
            ) { model.update(S.ENABLED, it) }
            FeatureSwitchNavigationCard(
                title = H.TITLE,
                checked = model.value(H.ENABLED),
                enabled = !model.busy,
                summary = "首页文字颜色设置",
                onNavigate = { navigate(H.ROUTE) },
            ) { model.update(H.ENABLED, it) }
        } else {
            FeatureSwitchCard(S.TITLE, model.value(S.ENABLED), !model.busy) { model.update(S.ENABLED, it) }
            Text("分别设置自己与对方消息在浅色、深色模式下的颜色，支持单色和水平双色渐变。",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            listOf(S.LEFT_LIGHT to "左侧浅色", S.RIGHT_LIGHT to "右侧浅色",
                S.LEFT_DARK to "左侧深色", S.RIGHT_DARK to "右侧深色").forEach { (key, title) ->
                GradientEditor(value = model.value(key), defaultValue = key.defaultValue(), title = title,
                    colorStops = 2, enabled = !model.busy, collapseDuplicate = true) { value ->
                    model.update(key, S.cleanColorSpec(value).ifEmpty { key.defaultValue() })
                }
            }
        }
    }
}
