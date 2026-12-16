package com.nice.mm.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.HomeCapsuleSettings as S

@Composable
internal fun HomeCapsulePage(model: SettingsModel) {
    Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
    FeatureSwitchCard(
        title = S.TITLE,
        checked = model.value(S.ENABLED),
        enabled = !model.busy,
    ) {
        model.update(S.ENABLED, it)
    }
    if (model.value(S.ENABLED)) {
        MonitorSection("外观调节") {
            PaymentChoiceRow("列表样式", model.value(S.STYLE),
                listOf("胶囊", "卡片"), !model.busy) {
                model.update(S.STYLE, it)
            }
            PaymentChoiceRow("阴影强度", model.value(S.SHADOW),
                listOf("关闭", "轻微", "适中", "明显", "较强"), !model.busy) {
                model.update(S.SHADOW, it)
            }
            MonitorSwitchRow("液态玻璃", model.value(S.GLASS), !model.busy) {
                model.update(S.GLASS, it)
            }
        }
    }
}
