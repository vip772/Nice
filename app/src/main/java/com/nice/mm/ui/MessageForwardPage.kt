package com.nice.mm.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.MessageForwardSettings as S

@Composable
internal fun MessageForwardPage(model: SettingsModel) {
    Text("N转发", style = MaterialTheme.typography.headlineSmall)
    FeatureSwitchCard("聊天消息转发", model.value(S.CHAT_ENABLED), !model.busy) { model.update(S.CHAT_ENABLED, it) }
    FeatureSwitchCard("多选消息转发", model.value(S.MULTI_ENABLED), !model.busy) { model.update(S.MULTI_ENABLED, it) }
    FeatureSwitchCard("收藏转发", model.value(S.FAVORITE_ENABLED), !model.busy) { model.update(S.FAVORITE_ENABLED, it) }
    FeatureSwitchCard("朋友圈转发", model.value(S.SNS_ENABLED), !model.busy) { model.update(S.SNS_ENABLED, it) }
}
