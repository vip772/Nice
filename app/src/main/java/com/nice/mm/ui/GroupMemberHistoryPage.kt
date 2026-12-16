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
        FeatureSwitchCard(
            title = S.TITLE,
            checked = model.value(S.ENABLED),
            enabled = !model.busy,
        ) {
            model.update(S.ENABLED, it)
        }
    }
}
