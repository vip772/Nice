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
            "适用于微信 8.0.80（3220）。在群聊或私聊引用他人发送的文字或图片，输入“#小薇 这是什么意思”或“#小薇 把背景改成蓝色”。原聊天只发送“小薇”。图片和指令交给微信内置助手后台处理，附上本次请求编号。微信未提供后台会话时会提示。在 Nice 查看回答或对比图片，点击发送才会把结果图发到原聊天。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
