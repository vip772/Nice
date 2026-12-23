package com.nice.mm.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.FloatingHomeBarSettings as S

/** The surrounding Page owns scrolling and NiceTheme; the source appearance options save immediately. */
@Composable
internal fun FloatingHomeBarPage(model: SettingsModel, navigate: (String) -> Unit) {
    val floating = model.value(S.FLOATING)
    val backdrop = model.value(S.BACKDROP)
    Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
    HomeBarSwitch(model, S.ENABLED, "启用首页悬浮底栏")
    HomeBarSwitch(model, S.FLOATING, "使用悬浮底栏")
    if (floating) {
        HomeBarSwitch(model, S.AUTO_HIDE, "自动隐藏底栏",
            "在主页对话列表向下滑动时带动画隐藏底栏，向上滑动恢复")
        HomeBarSwitch(model, S.BACKDROP, "启用液态玻璃效果")
        if (backdrop) {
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
    FeatureSwitchNavigationCard(
        title = S.CUSTOM_ICONS_TITLE,
        checked = model.value(S.CUSTOM_ICONS),
        enabled = !model.busy,
        onNavigate = { navigate(S.CUSTOM_ICONS_ROUTE) },
    ) {
        model.update(S.CUSTOM_ICONS, it)
    }
}

@Composable
internal fun FloatingHomeBarIconsPage(model: SettingsModel) {
    Text(S.CUSTOM_ICONS_TITLE, style = MaterialTheme.typography.headlineSmall)
    HomeBarSwitch(model, S.CUSTOM_ICONS, "启用自定义图标")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        S.SLOTS.forEach { slot -> key(slot) { HomeBarTabSettings(model, slot) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeBarTabSettings(model: SettingsModel, slot: S.Slot) {
    val icon = model.value(slot.icon())
    val label = model.value(slot.label())
    var editing by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.importHomeBarIcon(slot, uri)
    }
    OutlinedCard(Modifier.fillMaxWidth()) {
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { editing = true }, enabled = !model.busy,
                modifier = Modifier.widthIn(max = 140.dp)) {
                Column {
                    Text(slot.title(), style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface)
                    Text("图标文本：${label.ifEmpty { "空" }}", style = MaterialTheme.typography.bodySmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            TextButton(onClick = { picker.launch(arrayOf("image/png")) }, enabled = !model.busy) {
                Text(if (icon.isEmpty()) "选择图标" else "更换图标")
            }
            TextButton(onClick = {
                model.updateAll(mapOf(slot.icon() to "", slot.label() to slot.title()))
            }, enabled = !model.busy && (icon.isNotEmpty() || label != slot.title())) {
                Text("恢复默认")
            }
        }
    }
    if (editing) {
        var draft by rememberSaveable { mutableStateOf(label) }
        NiceAlertDialog(purpose = DialogPurpose.Edit, onDismissRequest = { editing = false }, title = { Text(slot.title() + "图标文本") },
            text = {
                OutlinedTextField(value = draft, onValueChange = { if (S.validLabel(it)) draft = it },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !model.busy)
            },
            confirmButton = {
                NiceDialogButton(onClick = { model.update(slot.label(), draft); editing = false }, enabled = !model.busy) { Text("确定") }
            },
            dismissButton = { NiceDialogButton(secondary = true, onClick = { editing = false }) { Text("取消") } })
    }
}

@Composable
private fun HomeBarSwitch(model: SettingsModel, setting: SettingKey<Boolean>, title: String, detail: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PaymentSwitchRow(title, model.value(setting), !model.busy) { model.update(setting, it) }
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
