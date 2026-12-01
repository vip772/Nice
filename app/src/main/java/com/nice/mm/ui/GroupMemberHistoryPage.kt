package com.nice.mm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.GroupMemberHistorySettings as S

/** Uses the shared Nice page spacing, typography, switch row, and settings persistence. */
@Composable
internal fun GroupMemberHistoryPage(model: SettingsModel) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
        PaymentSwitchRow(S.TITLE, model.value(S.ENABLED), !model.busy) {
            model.update(S.ENABLED, it)
        }
        Text(
            "在群成员资料页打开微信原生历史发言记录页面，不由 Nice 读取或保存聊天记录。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
