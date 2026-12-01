package com.nice.mm.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.MessageMenuGridSettings as S

internal object MessageMenuGridNavigation {
    const val COLUMNS = S.ROUTE + "/columns"
    const val ROWS = S.ROUTE + "/rows"

    fun owns(route: String?) = route == S.ROUTE || route == COLUMNS || route == ROWS

    fun parent(route: String?): String? = when (route) {
        COLUMNS, ROWS -> S.ROUTE
        S.ROUTE -> Categories.CHAT.route
        else -> null
    }
}

private val messageMenuColumnChoices = listOf("5个", "6个", "7个", "8个")
private val messageMenuRowChoices = listOf("3排", "4排", "5排")

/** The enclosing Nice Page owns scrolling; settings are written through SettingsModel. */
@Composable
internal fun MessageMenuGridPage(model: SettingsModel, route: String, navigate: (String) -> Unit) {
    when (route) {
        MessageMenuGridNavigation.COLUMNS -> {
            Text("横向图标数量", style = MaterialTheme.typography.headlineSmall)
            PaymentChoiceRow("每排图标数量", model.value(S.COLUMNS) - 5, messageMenuColumnChoices, !model.busy) {
                model.update(S.COLUMNS, it + 5)
            }
        }
        MessageMenuGridNavigation.ROWS -> {
            Text("竖向最多排数", style = MaterialTheme.typography.headlineSmall)
            PaymentChoiceRow("最多可见排数", model.value(S.MAX_ROWS) - 3, messageMenuRowChoices, !model.busy) {
                model.update(S.MAX_ROWS, it + 3)
            }
        }
        else -> {
            val enabled = model.value(S.ENABLED)
            Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
            PaymentSwitchRow(S.TITLE, enabled, !model.busy) {
                model.update(S.ENABLED, it)
            }
            if (enabled) {
                MessageMenuSettingRow("横向图标数量", "${model.value(S.COLUMNS)}个", !model.busy) {
                    navigate(MessageMenuGridNavigation.COLUMNS)
                }
                MessageMenuSettingRow("竖向最多排数", "${model.value(S.MAX_ROWS)}排", !model.busy) {
                    navigate(MessageMenuGridNavigation.ROWS)
                }
            }
        }
    }
}

@Composable
private fun MessageMenuSettingRow(title: String, value: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title, modifier = Modifier.weight(1f).padding(end = 12.dp),
                style = MaterialTheme.typography.titleMedium)
            Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
