package com.nice.mm.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.SwipeQuoteSettings as S

/** Second/third level pages use the same Nice Material 3 components and immediate persistence. */
@Composable
internal fun SwipeQuotePage(model: SettingsModel, section: String, navigate: (String) -> Unit) {
    when (section) {
        "" -> {
            Text("快捷引用复读", style = MaterialTheme.typography.headlineSmall)
            PaymentSwitchRow("左划引用", model.value(S.QUOTE_ENABLED), !model.busy) {
                model.update(S.QUOTE_ENABLED, it)
            }
            PaymentSwitchRow("右划复读", model.value(S.REPEAT_ENABLED), !model.busy) {
                model.update(S.REPEAT_ENABLED, it)
            }
            OutlinedCard(onClick = { navigate(S.ROUTE + "/fingerprint") }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("复读确认", style = MaterialTheme.typography.titleMedium)
                    Text("指纹模式", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        "fingerprint" -> {
            Text("指纹模式", style = MaterialTheme.typography.headlineSmall)
            Text("向右滑动消息后，点击指纹图标确认复读；点击空白处或返回取消。",
                style = MaterialTheme.typography.bodyLarge)
            Text("切换聊天或消息离开页面后，本次确认自动失效。",
                style = MaterialTheme.typography.bodyMedium)
        }
        else -> Text("该功能入口不可用")
    }
}
