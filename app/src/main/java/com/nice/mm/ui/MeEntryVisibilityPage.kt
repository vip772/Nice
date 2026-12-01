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
import com.nice.mm.core.feature.MeEntryVisibilitySettings as S

/** The shared Nice Page owns scrolling and theme; the source's three groups stay on one page. */
@Composable
internal fun MeEntryVisibilityPage(model: SettingsModel) {
    Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
    Text("我页面条目", style = MaterialTheme.typography.titleMedium)
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            S.Entry.values().forEach { entry ->
                PaymentSwitchRow("隐藏${entry.title}", model.value(entry.key), !model.busy) {
                    model.update(entry.key, it)
                }
            }
        }
    }
    Text("主页电脑登录", style = MaterialTheme.typography.titleMedium)
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            PaymentSwitchRow("隐藏电脑登录状态", model.value(S.COMPUTER), !model.busy) {
                model.update(S.COMPUTER, it)
            }
        }
    }
    Text("输入框语音图标", style = MaterialTheme.typography.titleMedium)
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            PaymentSwitchRow("隐藏输入框语音图标", model.value(S.VOICE), !model.busy) {
                model.update(S.VOICE, it)
            }
        }
    }
}
