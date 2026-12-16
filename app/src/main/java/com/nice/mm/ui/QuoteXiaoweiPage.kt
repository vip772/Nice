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
import com.nice.mm.core.feature.QuoteXiaoweiSettings as S

@Composable
internal fun QuoteXiaoweiPage(model: SettingsModel) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
        FeatureSwitchCard(
            title = S.TITLE,
            checked = model.value(S.ENABLED),
            enabled = !model.busy,
        ) { model.update(S.ENABLED, it) }
        Text(
            "仅适用于微信 8.0.80（3220）。引用他人的一张图片后发送“#小薇 修改要求”，原聊天只发送“小薇”。在 Nice 弹窗中查看结果，左右拖动分界线对比，点击发送后才会发送图片到原聊天。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
