package com.nice.mm.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.FloatingChatFooterSettings as Footer
import com.nice.mm.core.feature.FloatingChatHeaderSettings as Header
import com.nice.mm.core.feature.FloatingHomeBarSettings as HomeBar
import com.nice.mm.core.feature.FloatingGroupStatisticsSettings as Statistics
import kotlin.math.roundToInt

internal const val FLOATING_EXTENSION_ROUTE = "floating-extension"
internal const val FLOATING_EXTENSION_TITLE = "悬浮扩展"

/** Settings content uses the existing Page scroll owner and the surrounding Nice theme. */
@Composable
internal fun FloatingExtensionPage(model: SettingsModel, section: String, navigate: (String) -> Unit) {
    when (section) {
        "header" -> FloatingHeaderSettingsPage(model)
        "footer" -> FloatingFooterSettingsPage(model)
        "home-bar" -> FloatingHomeBarPage(model, navigate)
        "home-bar/custom-icons" -> FloatingHomeBarIconsPage(model)
        "group-statistics" -> {
            Text(Statistics.TITLE, style = MaterialTheme.typography.headlineSmall)
            PaymentSwitchRow("启用" + Statistics.TITLE, model.value(Statistics.ENABLED), !model.busy) {
                model.update(Statistics.ENABLED, it)
            }
            PaymentSwitchRow(Statistics.FRIEND_DIRECT_TITLE, model.value(Statistics.FRIEND_DIRECT_ENABLED), !model.busy) {
                model.update(Statistics.FRIEND_DIRECT_ENABLED, it)
            }
        }
        else -> {
            Text(FLOATING_EXTENSION_TITLE, style = MaterialTheme.typography.headlineSmall)
            FloatingFeatureRow(model, Header.TITLE, Header.ENABLED) { navigate(Header.ROUTE) }
            FloatingFeatureRow(model, Footer.TITLE, Footer.ENABLED) { navigate(Footer.ROUTE) }
            FloatingFeatureRow(model, HomeBar.TITLE, HomeBar.ENABLED) { navigate(HomeBar.ROUTE) }
            FloatingFeatureRow(model, Statistics.TITLE, Statistics.ENABLED) { navigate(Statistics.ROUTE) }
        }
    }
}

@Composable
internal fun FloatingFeatureRow(
    model: SettingsModel,
    title: String,
    enabledKey: SettingKey<Boolean>,
    openSettings: () -> Unit
) {
    OutlinedCard(onClick = openSettings, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title, modifier = Modifier.weight(1f).padding(end = 12.dp),
                style = MaterialTheme.typography.titleMedium)
            Switch(checked = model.value(enabledKey), enabled = !model.busy,
                onCheckedChange = { model.update(enabledKey, it) })
        }
    }
}

@Composable
private fun FloatingHeaderSettingsPage(model: SettingsModel) {
    Text(Header.TITLE, style = MaterialTheme.typography.headlineSmall)
    val separated = model.value(Header.LAYOUT_STYLE) == "SEPARATED"
    PaymentChoiceRow("布局", if (separated) 1 else 0, listOf("一体式", "分体式"), !model.busy) {
        model.update(Header.LAYOUT_STYLE, if (it == 1) "SEPARATED" else "INTEGRATED")
    }
    if (separated) FloatingIntegerSlider(model, Header.COMPONENT_GAP, "组件间距", 0..24)
    FloatingIntegerSlider(model, Header.CORNER_RADIUS, "圆角", 0..32)
    FloatingIntegerSlider(model, Header.SIDE_MARGIN, "侧边距", 0..32)
    FloatingIntegerSlider(model, Header.TOP_GAP, "顶部间距", 0..24)
    FloatingIntegerSlider(model, Header.CARD_GAP, "下方卡片间距", 0..24)
    FloatingIntegerSlider(model, Header.ELEVATION, "阴影", 0..16)
}

@Composable
private fun FloatingFooterSettingsPage(model: SettingsModel) {
    Text(Footer.TITLE, style = MaterialTheme.typography.headlineSmall)
    PaymentSwitchRow("表情与工具菜单显示在输入框上方", model.value(Footer.PANEL_ABOVE), !model.busy) {
        model.update(Footer.PANEL_ABOVE, it)
    }
    FloatingIntegerSlider(model, Footer.CORNER_RADIUS, "圆角", 0..32)
    FloatingIntegerSlider(model, Footer.SIDE_MARGIN, "侧边距", 0..32)
    FloatingIntegerSlider(model, Footer.BOTTOM_GAP, "底部间距", 0..24)
    FloatingIntegerSlider(model, Footer.ELEVATION, "阴影", 0..16)
}

@Composable
internal fun FloatingIntegerSlider(
    model: SettingsModel,
    key: SettingKey<Int>,
    title: String,
    range: IntRange,
    unit: String = "dp",
    step: Int = 1
) {
    val value = model.value(key).coerceIn(range)
    Column {
        Text("$title：$value$unit", style = MaterialTheme.typography.bodyMedium)
        Slider(value = value.toFloat(), onValueChange = {
            val snapped = range.first + ((it - range.first) / step).roundToInt() * step
            model.update(key, snapped.coerceIn(range), deferred = true)
        }, valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = ((range.last - range.first) / step - 1).coerceAtLeast(0), enabled = !model.busy,
            onValueChangeFinished = model::flushEdits)
    }
}
