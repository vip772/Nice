package com.nice.mm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.QuickReadSettings
import com.nice.mm.core.feature.RemoveRestrictionsSettings

@Composable
internal fun QuickReadPage(model: SettingsModel) {
    ChatUtilitySetting(
        model,
        QuickReadSettings.TITLE,
        "拖拽已读",
        "向上拖动微信底部的未读角标，将全部会话标为已读。",
        QuickReadSettings.ENABLED,
    )
}

private enum class Restriction(
    val title: String,
    val detail: String,
    val setting: SettingKey<Boolean>,
) {
    TYPING("拦截正在输入上报", "输入文字时，向对方隐藏正在输入状态。", RemoveRestrictionsSettings.TYPING),
    CALL_MEDIA(
        "移除通话媒体限制",
        "通话时允许播放语音和视频，并打开聊天拍摄。",
        RemoveRestrictionsSettings.CALL_MEDIA,
    ),
    FORWARD(
        "移除转发限制",
        "允许微信原生转发选择超过 9 个会话，实际发送能力由微信决定。",
        RemoveRestrictionsSettings.FORWARD,
    ),
}

@Composable
internal fun RemoveRestrictionsPage(model: SettingsModel) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(RemoveRestrictionsSettings.TITLE, style = MaterialTheme.typography.headlineSmall)
        Restriction.entries.forEachIndexed { index, entry ->
            if (index > 0) HorizontalDivider()
            MonitorSwitchRow(
                entry.title,
                model.value(entry.setting),
                !model.busy,
                entry.detail,
            ) { model.update(entry.setting, it) }
        }
    }
}
@Composable
private fun ChatUtilitySetting(
    model: SettingsModel,
    title: String,
    switchTitle: String,
    detail: String,
    setting: SettingKey<Boolean>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        PaymentSwitchRow(switchTitle, model.value(setting), !model.busy) {
            model.update(setting, it)
        }
        Text(
            detail,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
