package com.nice.mm.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.SwipeQuoteSettings as S

/** Independent swipe switches use Nice styling and immediate persistence. */
@Composable
internal fun SwipeQuotePage(model: SettingsModel) {
    Text("快捷引用复读", style = MaterialTheme.typography.headlineSmall)
    FeatureSwitchCard("左划引用", model.value(S.QUOTE_ENABLED), !model.busy) {
        model.update(S.QUOTE_ENABLED, it)
    }
    FeatureSwitchCard("右划复读", model.value(S.REPEAT_ENABLED), !model.busy) {
        model.update(S.REPEAT_ENABLED, it)
    }
}
