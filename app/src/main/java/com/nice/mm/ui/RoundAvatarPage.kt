package com.nice.mm.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.RoundAvatarSettings as S

/** Shared Nice Page owns theme/scrolling; a gesture only persists its final normalized value. */
@Composable
internal fun RoundAvatarPage(model: SettingsModel) {
    val saved = model.value(S.RADIUS_PERCENT)
    var percent by remember(saved) { mutableFloatStateOf(saved.toFloat()) }
    Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
    FeatureSwitchCard("启用圆形头像", model.value(S.ENABLED), !model.busy) { model.update(S.ENABLED, it) }
    Text("统一应用到微信界面和通知头像", style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (model.value(S.ENABLED)) {
        Text("圆角弧度 ${percent.toInt()}%", style = MaterialTheme.typography.titleMedium)
        Slider(value = percent, onValueChange = { percent = kotlin.math.round(it) },
            onValueChangeFinished = { model.update(S.RADIUS_PERCENT, percent.toInt()) },
            valueRange = S.MIN_PERCENT.toFloat()..S.MAX_PERCENT.toFloat(), steps = 39,
            enabled = !model.busy, modifier = Modifier.fillMaxWidth())
    }
}
