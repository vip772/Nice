package com.nice.mm.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.SnsCardSettings as S

@Composable
internal fun SnsCardPage(model: SettingsModel) {
    Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
    FeatureSwitchCard(
        title = S.TITLE,
        checked = model.value(S.ENABLED),
        enabled = !model.busy,
    ) { model.update(S.ENABLED, it) }
}
