package com.nice.mm.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.QuickTerminateSettings as S
import com.nice.mm.core.feature.QuickSettingsSettings as Q

@Composable
internal fun QuickTerminatePage(model: SettingsModel) {
    Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
    FeatureSwitchCard(
        title = S.TITLE,
        checked = model.value(S.ENABLED),
        enabled = !model.busy,
    ) {
        model.update(S.ENABLED, it)
    }
    FeatureSwitchCard(
        title = Q.TITLE,
        checked = model.value(Q.ENABLED),
        enabled = !model.busy,
    ) {
        model.update(Q.ENABLED, it)
    }
}
