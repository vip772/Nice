package com.nice.mm.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.HomeCapsuleSettings as S

@Composable
internal fun HomeCapsulePage(model: SettingsModel) {
    Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
    MonitorSection("功能设置") {
        MonitorSwitchRow(S.TITLE, model.value(S.ENABLED), !model.busy) {
            model.update(S.ENABLED, it)
        }
    }
}
