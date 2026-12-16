package com.nice.mm.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

/** The enclosing Nice Page owns scrolling; legacy parameter routes remain compatible. */
@Composable
internal fun MessageMenuGridPage(model: SettingsModel, route: String, navigate: (String) -> Unit) {
    when (route) {
        MessageMenuGridNavigation.COLUMNS -> {
            Text("横向图标数量", style = MaterialTheme.typography.headlineSmall)
            PaymentChoiceRow("每排图标数量", model.value(S.COLUMNS) - 5, messageMenuColumnChoices, !model.busy) {
                model.update(S.COLUMNS, it + 5)
                navigate(S.ROUTE)
            }
        }
        MessageMenuGridNavigation.ROWS -> {
            Text("竖向最多排数", style = MaterialTheme.typography.headlineSmall)
            PaymentChoiceRow("最多可见排数", model.value(S.MAX_ROWS) - 3, messageMenuRowChoices, !model.busy) {
                model.update(S.MAX_ROWS, it + 3)
                navigate(S.ROUTE)
            }
        }
        else -> {
            val enabled = model.value(S.ENABLED)
            Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
            FeatureSwitchCard(S.TITLE, enabled, !model.busy) {
                model.update(S.ENABLED, it)
            }
            if (enabled) {
                PaymentChoiceRow("横向图标数量", model.value(S.COLUMNS) - 5, messageMenuColumnChoices, !model.busy) {
                    model.update(S.COLUMNS, it + 5)
                }
                PaymentChoiceRow("竖向最多排数", model.value(S.MAX_ROWS) - 3, messageMenuRowChoices, !model.busy) {
                    model.update(S.MAX_ROWS, it + 3)
                }
            }
        }
    }
}
