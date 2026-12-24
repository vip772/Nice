package com.nice.mm.ui
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.SecureMessageSettings as S
@Composable
internal fun SecureMessagePage(model: SettingsModel) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
        FeatureSwitchCard(S.TITLE, model.value(S.ENABLED), !model.busy) { model.update(S.ENABLED, it) }
        if (model.value(S.ENABLED)) {
            MonitorSwitchRow("文字", model.value(S.TEXT), !model.busy) { model.update(S.TEXT, it) }
            MonitorSwitchRow("图片", model.value(S.IMAGE), !model.busy) { model.update(S.IMAGE, it) }
            MonitorSwitchRow("视频", model.value(S.VIDEO), !model.busy) { model.update(S.VIDEO, it) }
            MonitorSwitchRow("链接", model.value(S.LINK), !model.busy) { model.update(S.LINK, it) }
            MonitorSwitchRow("表情包", model.value(S.EMOJI), !model.busy) { model.update(S.EMOJI, it) }
        }
        FeatureSwitchCard(S.ANTI_TITLE, model.value(S.ANTI), !model.busy) { model.update(S.ANTI, it) }
        if (model.message.isNotEmpty()) Text(model.message, style = MaterialTheme.typography.bodyMedium)
    }
}