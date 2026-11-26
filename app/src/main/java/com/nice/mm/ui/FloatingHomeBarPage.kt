package com.nice.mm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.FloatingHomeBarSettings as S

/** The surrounding Page owns scrolling and NiceTheme; the source appearance options save immediately. */
@Composable
internal fun FloatingHomeBarPage(model: SettingsModel) {
    val floating = model.value(S.FLOATING)
    val backdrop = model.value(S.BACKDROP)
    Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
    HomeBarSwitch(model, S.ENABLED, "启用首页悬浮底栏")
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
}

@Composable
private fun HomeBarSwitch(model: SettingsModel, setting: SettingKey<Boolean>, title: String, detail: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PaymentSwitchRow(title, model.value(setting), !model.busy) { model.update(setting, it) }
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
