package com.nice.mm.ui

import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.MonetPalette
import com.nice.mm.core.feature.MonetPalette.Role
import com.nice.mm.core.feature.MonetSettings
import java.util.EnumMap
import java.util.Locale

/** Stateless settings binding; only unconfirmed colour edits remain local to the dialog. */
@Composable
internal fun MonetPage(model: SettingsModel) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val source = model.value(MonetSettings.SOURCE)
    val seed = model.value(MonetSettings.SEED)
    val mode = model.value(MonetSettings.MODE)
    val palettes = remember(context, configuration, source, seed) {
        listOf(false, true).map { dark -> previewPalette(context, source, seed, dark) }
    }
    var resetOpen by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(MonetSettings.TITLE, style = MaterialTheme.typography.headlineSmall)
        FeatureSwitchCard("启用莫奈取色", model.value(MonetSettings.ENABLED), !model.busy) {
            model.update(MonetSettings.ENABLED, it)
        }
        Text("仅为已适配的微信原生控件应用主题色。头像、图片、视频和表情保留原色；同色图标的不同业务含义可能无法区分。",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PaymentChoiceRow("取色来源", if (source == MonetSettings.CUSTOM) 1 else 0,
                    listOf("跟随系统", "自定义基色"), !model.busy) {
                    model.update(MonetSettings.SOURCE, if (it == 1) MonetSettings.CUSTOM else MonetSettings.SYSTEM)
                }
                PaymentChoiceRow("明暗模式", listOf(MonetSettings.AUTO, MonetSettings.LIGHT, MonetSettings.DARK).indexOf(mode),
                    listOf("跟随微信", "浅色配色", "深色配色"), !model.busy) {
                    model.update(MonetSettings.MODE, listOf(MonetSettings.AUTO, MonetSettings.LIGHT, MonetSettings.DARK)[it])
                }
                if (source == MonetSettings.SYSTEM) {
                    Text(if (Build.VERSION.SDK_INT >= 31)
                        "使用系统生成的动态色板；更换系统配色后，在微信恢复前台或重新进入页面时更新。"
                    else "Android 12 以下无法读取系统莫奈色板，将使用下方基色生成配色。",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text("自定义配色使用独立 OKLCH 算法生成浅深色板，不是 Google HCT 算法。",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (source == MonetSettings.CUSTOM || Build.VERSION.SDK_INT < 31) {
                    MonetSeedEditor(model, seed)
                }
            }
        }
        Text("配色预览", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MonetPreview(palettes[0], Modifier.weight(1f))
            MonetPreview(palettes[1], Modifier.weight(1f))
        }
        Text("浅色与深色色板示意；实际微信控件以适配范围为准。文字与对应背景配对应用，以保持可读性。",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("应用范围", style = MaterialTheme.typography.titleMedium)
                listOf(
                    "页面与卡片背景" to MonetSettings.SURFACES,
                    "按钮、图标与选中状态" to MonetSettings.ACCENTS,
                    "文字与提示文字" to MonetSettings.TEXT,
                    "聊天气泡与气泡文字" to MonetSettings.BUBBLES,
                    "状态栏与导航栏" to MonetSettings.SYSTEM_BARS,
                ).forEach { (title, key) ->
                    PaymentSwitchRow(title, model.value(key), !model.busy) { model.update(key, it) }
                }
            }
        }
        Text("关闭文字范围时保留原生背景与气泡，避免混用明暗导致低对比。四页沉浸的图片背景和已识别的独立自定义颜色优先保留。已适配微信 8.0.78 的原生开关、正文及已核对的左右气泡；照片、视频、自定义聊天图片、未知气泡、小程序和网页保留原色。实际显示与观感仍需实机验收。关闭后恢复本功能拥有的修改，个别已打开页面可能需重新进入。",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = { resetOpen = true }, enabled = !model.busy,
            modifier = Modifier.fillMaxWidth()) { Text("恢复默认") }
    }
    if (resetOpen) NiceAlertDialog(
        purpose = DialogPurpose.Destructive,
        onDismissRequest = { resetOpen = false },
        title = { Text("恢复莫奈取色默认设置？") },
        text = { Text("将关闭本功能，恢复系统取色、跟随微信明暗、默认基色及全部应用范围。其他功能的设置保持不变。") },
        confirmButton = { NiceDialogButton(danger = true, onClick = { model.resetMonet(); resetOpen = false }, enabled = !model.busy) { Text("恢复默认") } },
        dismissButton = { NiceDialogButton(secondary = true, onClick = { resetOpen = false }) { Text("取消") } },
    )
}

private fun previewPalette(context: Context, source: String, seed: String, dark: Boolean): MonetPalette {
    if (source == MonetSettings.SYSTEM && Build.VERSION.SDK_INT >= 31) {
        val resolved = EnumMap<Role, Int>(Role::class.java)
        Role.values().forEach { role ->
            val name = MonetPalette.systemColorName(role, dark) ?: return@forEach
            val id = context.resources.getIdentifier(name, "color", "android")
            if (id != 0) runCatching { context.resources.getColor(id, context.theme) }
                .getOrNull()?.let { resolved[role] = it }
        }
        if (resolved.containsKey(Role.PRIMARY) && resolved.containsKey(Role.SURFACE))
            return MonetPalette.fromSystem(dark, resolved)
    }
    return MonetPalette.custom(MonetPalette.parseSeed(seed), dark)
}

@Composable
private fun MonetPreview(palette: MonetPalette, modifier: Modifier) {
    fun color(role: Role) = Color(palette.color(role))
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = color(Role.BACKGROUND),
        contentColor = color(Role.ON_SURFACE), border = androidx.compose.foundation.BorderStroke(1.dp, color(Role.OUTLINE))) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (palette.isDark) "深色" else "浅色", style = MaterialTheme.typography.labelLarge)
            Text("微信", style = MaterialTheme.typography.titleMedium)
            HorizontalDivider(color = color(Role.DIVIDER))
            Surface(color = color(Role.BUBBLE_INCOMING), contentColor = color(Role.ON_BUBBLE_INCOMING),
                shape = MaterialTheme.shapes.small) {
                Text("你好", Modifier.padding(horizontal = 10.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
            }
            Surface(modifier = Modifier.align(Alignment.End), color = color(Role.BUBBLE_OUTGOING),
                contentColor = color(Role.ON_BUBBLE_OUTGOING), shape = MaterialTheme.shapes.small) {
                Text("配色预览", Modifier.padding(horizontal = 10.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
            }
            Surface(color = color(Role.PRIMARY), contentColor = color(Role.ON_PRIMARY),
                shape = MaterialTheme.shapes.small) {
                Text("选中状态", Modifier.padding(horizontal = 10.dp, vertical = 8.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun MonetSeedEditor(model: SettingsModel, saved: String) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).background(Color(MonetPalette.parseSeed(saved)), MaterialTheme.shapes.small))
        Text(saved.uppercase(Locale.ROOT), Modifier.weight(1f).padding(start = 12.dp))
        TextButton(onClick = { open = true }, enabled = !model.busy) { Text("编辑基色") }
    }
    if (!open) return
    var hex by remember(saved) { mutableStateOf(saved) }
    var selected by remember(saved) { mutableIntStateOf(MonetPalette.parseSeed(saved)) }
    val hsv = remember(selected) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(selected, it) }
    }
    val valid = MonetSettings.validSeed(hex)
    NiceAlertDialog(
        purpose = DialogPurpose.Color,
        onDismissRequest = { open = false },
        title = { Text("自定义基色") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth().height(40.dp).background(Color(selected), MaterialTheme.shapes.small))
                SpectrumPalette(hsv[0], hsv[1], hsv[2]) { hue, saturation, brightness ->
                    selected = android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness))
                    hex = String.format(Locale.ROOT, "#%06X", selected and 0xffffff)
                }
                OutlinedTextField(value = hex, onValueChange = {
                    hex = it.take(16)
                    if (MonetSettings.validSeed(hex)) selected = MonetPalette.parseSeed(hex)
                }, label = { Text("#RRGGBB") }, singleLine = true, isError = !valid,
                    supportingText = { Text(if (valid) "选择颜色后点保存生效" else "请输入 # 加六位十六进制颜色值") })
                TextButton(onClick = { hex = MonetSettings.DEFAULT_SEED; selected = MonetPalette.parseSeed(hex) }) { Text("使用默认基色") }
            }
        },
        confirmButton = {
            NiceDialogButton(onClick = {
                model.update(MonetSettings.SEED, hex.uppercase(Locale.ROOT))
                open = false
            }, enabled = valid && !model.busy) { Text("保存") }
        },
        dismissButton = { NiceDialogButton(secondary = true, onClick = { open = false }) { Text("取消") } },
    )
}
