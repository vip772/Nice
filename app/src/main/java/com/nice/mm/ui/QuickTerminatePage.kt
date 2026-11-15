package com.nice.mm.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.QuickTerminateSettings as S

@Composable
internal fun QuickTerminatePage(model: SettingsModel) {
    Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
    PaymentSwitchRow(S.TITLE, model.value(S.ENABLED), !model.busy) {
        model.update(S.ENABLED, it)
    }
    Text("在微信首页右上角「＋」菜单中添加一键强停，点击后结束当前微信进程。",
        style = MaterialTheme.typography.bodyMedium)
}
