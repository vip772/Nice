package com.nice.mm.ui
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.FakeScanCameraSettings as S
@Composable
internal fun FakeScanCameraPage(model: SettingsModel) {
    Column(Modifier.fillMaxWidth()) {
        Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
        FeatureSwitchCard(
            title = S.TITLE,
            checked = model.value(S.ENABLED),
            enabled = !model.busy,
        ) { model.update(S.ENABLED, it) }
    }
}
