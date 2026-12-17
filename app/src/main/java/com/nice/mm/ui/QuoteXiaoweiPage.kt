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
            "适用于微信 8.0.80（3220）。引用他人发来的文字或图片，输入“小薇 这是什么意思”或“小薇 把背景去掉”。" +
                "原聊天会显示完整指令，例如“小薇把背景去掉”，群成员或对方都能看到。" +
                "引用内容和指令会交给微信内置助手。图片请求会附上仅供助手使用的编号。点击发送才会把结果图发到原聊天。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
