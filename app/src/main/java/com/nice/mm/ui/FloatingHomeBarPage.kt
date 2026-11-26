package com.nice.mm.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.FloatingHomeBarSettings as S

/** The surrounding Page owns scrolling and NiceTheme; the source appearance options save immediately. */
@Composable
internal fun FloatingHomeBarPage(model: SettingsModel) {
    var managingPages by remember { mutableStateOf(false) }
    val floating = model.value(S.FLOATING)
    val backdrop = model.value(S.BACKDROP)
    Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
    HomeBarSwitch(model, S.ENABLED, "启用首页悬浮底栏")
    OutlinedCard(onClick = { if (!model.busy) managingPages = true }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("页面管理", style = MaterialTheme.typography.titleMedium)
            Text("开关页面及调整顺序，下次启动微信生效", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    HomeBarSwitch(model, S.ANIMATE_PAGE_CHANGE, "启用页面切换动画",
        "点击标签时滑动切换页面，而非直接跳转")
    HomeBarSwitch(model, S.FLOATING, "使用悬浮底栏")
    if (floating) {
        HomeBarSwitch(model, S.AUTO_HIDE, "自动隐藏底栏",
            "在主页对话列表向下滑动时带动画隐藏底栏，向上滑动恢复")
        HomeBarSwitch(model, S.BACKDROP, "启用液态玻璃效果")
        if (backdrop) {
            HomeBarSwitch(model, S.GRAVITY_HIGHLIGHT, "动态重力高光",
                "根据设备姿态旋转玻璃高光，会持续使用旋转传感器")
            FloatingIntegerSlider(model, S.BLUR_RADIUS, "模糊半径",
                S.MIN_BLUR_RADIUS..S.MAX_BLUR_RADIUS, unit = "px")
            if (model.value(S.BLUR_RADIUS) == 0) {
                Text("关闭模糊，背景完全透明", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    HomeBarSwitch(model, S.NATIVE_ICONS, "使用微信原生图标")
    if (floating) HomeBarSwitch(model, S.HIDE_LABELS, "隐藏标签文本")
    FloatingIntegerSlider(model, S.SCALE_PERCENT, "底栏缩放", S.MIN_SCALE_PERCENT..S.MAX_SCALE_PERCENT,
        unit = "%", step = S.SCALE_STEP)
    HomeBarSwitch(model, S.FINDER_BADGE, "显示“发现”标签角标", "包含朋友圈新通知数量等")
    if (managingPages) HomeBarPageManagementDialog(model) { managingPages = false }
}

@Composable
private fun HomeBarSwitch(model: SettingsModel, setting: SettingKey<Boolean>, title: String, detail: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PaymentSwitchRow(title, model.value(setting), !model.busy) { model.update(setting, it) }
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Drafts are local to this dialog. Only confirmation publishes both page fields in one transaction. */
@Composable
private fun HomeBarPageManagementDialog(model: SettingsModel, dismiss: () -> Unit) {
    val order = remember { mutableStateListOf<Int>().apply { addAll(S.normalizedTabOrder(model.value(S.TAB_ORDER))) } }
    val enabled = remember {
        mutableStateListOf<Int>().apply { addAll(S.normalizedEnabledTabIndices(model.value(S.ENABLED_TABS))) }
    }
    fun move(index: Int, direction: Int): Boolean {
        if (model.busy) return false
        val position = order.indexOf(index)
        val destination = position + direction
        if (position < 0 || destination !in order.indices) return false
        order.add(destination, order.removeAt(position))
        return true
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text("页面管理") }, text = {
        Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("显示与顺序", style = MaterialTheme.typography.titleSmall)
            Text("长按拖动手柄调整顺序，关闭所有页面将隐藏底栏。确定后，下次启动微信生效。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            order.forEach { tab ->
                key(tab) {
                    var rowHeight by remember { mutableIntStateOf(1) }
                    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).onSizeChanged { rowHeight = it.height.coerceAtLeast(1) },
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp).semantics {
                            customActions = buildList {
                                if (order.indexOf(tab) > 0) add(CustomAccessibilityAction("上移${S.tabLabel(tab)}") { move(tab, -1) })
                                if (order.indexOf(tab) < order.lastIndex) add(CustomAccessibilityAction("下移${S.tabLabel(tab)}") { move(tab, 1) })
                            }
                        }.pointerInput(tab, model.busy) {
                            if (!model.busy) {
                                var distance = 0f
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { distance = 0f },
                                    onDragEnd = { distance = 0f },
                                    onDragCancel = { distance = 0f },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        distance += amount.y
                                        while (distance >= rowHeight && move(tab, 1)) distance -= rowHeight
                                        while (distance <= -rowHeight && move(tab, -1)) distance += rowHeight
                                    }
                                )
                            }
                        }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.DragHandle, contentDescription = "长按拖动${S.tabLabel(tab)}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(S.tabLabel(tab), Modifier.weight(1f).padding(horizontal = 8.dp),
                            style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = tab in enabled, enabled = !model.busy, onCheckedChange = { checked ->
                            if (checked) {
                                if (tab !in enabled) enabled.add(tab)
                            } else enabled.remove(tab)
                        })
                    }
                }
            }
        }
    }, confirmButton = {
        TextButton(enabled = !model.busy, onClick = {
            model.updateAll(linkedMapOf(
                S.TAB_ORDER to S.tabOrder(order.toList()),
                S.ENABLED_TABS to S.enabledTabs(enabled.toList())
            ))
            dismiss()
        }) { Text("确定") }
    }, dismissButton = { TextButton(onClick = dismiss) { Text("取消") } })
}
