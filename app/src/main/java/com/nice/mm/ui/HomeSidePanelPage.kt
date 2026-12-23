package com.nice.mm.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.HomeSidePanelSettings as S
import com.nice.mm.core.feature.ImmersiveSettings as I

private val sideSections =
    listOf(
        "appearance" to "侧屏外观",
        "profile" to "头像与电弧",
        "cards" to "卡片与排序",
        "photo" to "图片与视频",
        "weather" to "天气",
        "shortcuts" to "快捷入口",
    )

@Composable
internal fun HomeSidePanelPage(model: SettingsModel, section: String, navigate: (String) -> Unit) {
    Text(
        sideSections.firstOrNull { it.first == section }?.second ?: S.TITLE,
        style = MaterialTheme.typography.headlineSmall,
    )
    when (section) {
        "appearance" -> {
            SideMedia(model, S.BACKGROUND, "侧屏背景")
            SideFloat(model, S.PANEL_OPACITY, "背景不透明度", 0f..1f)
            SideSwitch(model, S.PANEL_EFFECT, "整体动态特效")
            PaymentChoiceRow(
                "特效样式",
                if (model.value(S.PANEL_EFFECT_KIND) == "orbit") 1 else 0,
                listOf("极光流幕", "星轨脉冲"),
                !model.busy,
            ) {
                model.update(S.PANEL_EFFECT_KIND, if (it == 0) "aurora" else "orbit")
            }
        }
        "profile" -> {
            SideSwitch(model, S.SHOW_PROFILE, "首页显示头像与昵称")
            SideSwitch(model, S.AVATAR_EFFECT_ENABLE, "首页头像流光")
            SideSwitch(model, S.AVATAR_EFFECT_LIGHTNING, "首页头像精细电弧")
            GradientEditor(model, S.AVATAR_EFFECT_COLOR, "首页电弧颜色")
            SideFloat(model, S.AVATAR_EFFECT_WIDTH, "首页电弧宽度", .5f..6f)
            SideInt(model, S.AVATAR_EFFECT_SPEED, "流动周期", 800..8000, "ms")
            SideSwitch(model, S.PANEL_LIGHTNING, "侧屏头像精细电弧")
            GradientEditor(model, S.PANEL_LIGHTNING_COLORS, "侧屏电弧颜色")
            SideFloat(model, S.PANEL_LIGHTNING_WIDTH, "侧屏电弧宽度", .5f..6f)
        }
        "cards" -> {
            SideText(model, S.SIGNATURE, "时钟卡片签名")
            val ids =
                listOf("clock", "photo", "shortcuts", "weather") +
                    model.value(S.EXTRA_PHOTOS).split(',').filter(String::isNotBlank)
            val order =
                (model.value(S.PANEL_CARD_ORDER).split(',').filter { it in ids } + ids).distinct()
            val names =
                mapOf("clock" to "时钟", "photo" to "图片与视频", "shortcuts" to "快捷入口", "weather" to "天气")
            order.forEachIndexed { index, id ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        SideSwitch(
                            model,
                            sideKey("panel_card_enabled_$id"),
                            names[id] ?: "图片卡片 ${id.takeLast(1)}",
                        )
                        SideFloat(model, sideKey("panel_card_opacity_$id"), "卡片不透明度", 0f..1f)
                        Row {
                            fun move(delta: Int) {
                                val next = order.toMutableList()
                                java.util.Collections.swap(next, index, index + delta)
                                model.update(S.PANEL_CARD_ORDER, next.joinToString(","))
                            }
                            if (index > 0)
                                TextButton(onClick = { move(-1) }, enabled = !model.busy) {
                                    Text("上移")
                                }
                            if (index < order.lastIndex)
                                TextButton(onClick = { move(1) }, enabled = !model.busy) {
                                    Text("下移")
                                }
                        }
                    }
                }
            }
        }
        "photo" -> {
            val extras = model.value(S.EXTRA_PHOTOS).split(',').filter(String::isNotBlank)
            (listOf("photo") + extras).forEachIndexed { index, id ->
                SideMedia(model, sideKey(id), if (index == 0) "主图片卡片" else "图片卡片 $index", true)
                SideInt(model, sideKey("${id}_height"), "显示高度", 80..500, "dp")
                if (id != "photo")
                    TextButton(
                        onClick = {
                            model.update(sideKey<String>(id), "", deferred = true)
                            model.update(
                                S.EXTRA_PHOTOS,
                                extras.filter { it != id }.joinToString(","),
                            )
                        },
                        enabled = !model.busy,
                    ) {
                        Text("删除此卡片")
                    }
            }
            if (extras.size < 8)
                OutlinedButton(
                    onClick = {
                        val next =
                            (1..8)
                                .map { "photo_" + it.toString(16).padStart(8, '0') }
                                .first { it !in extras }
                        model.update(S.EXTRA_PHOTOS, (extras + next).joinToString(","))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !model.busy,
                ) {
                    Text("添加图片卡片")
                }
        }
        "weather" -> {
            SideSwitch(model, S.PANEL_CARD_ENABLED_WEATHER, "显示天气卡片")
            SideSwitch(model, S.WEATHER_SEVEN_DAY, "七日预报")
            Text("当前城市：${model.value(S.WEATHER_CITY).ifBlank { "在侧屏天气卡片点击定位" }}")
            SideCity(model)
        }
        "shortcuts" -> {
            val options =
                listOf(
                    "qrcode" to "二维码",
                    "pay" to "收付款",
                    "service" to "服务",
                    "favorite" to "收藏",
                    "scan" to "扫一扫",
                    "clear_unread" to "清空未读",
                    "settings" to "微信设置",
                    "wallet" to "钱包",
                )
            val selected = model.value(S.SHORTCUTS).split(',').filter(String::isNotBlank)
            options.forEach { (id, name) ->
                PaymentSwitchRow(name, id in selected, !model.busy) {
                    model.update(
                        S.SHORTCUTS,
                        (if (it) selected + id else selected - id).distinct().joinToString(","),
                    )
                }
            }
            Text("可在侧屏中长按拖动快捷入口调整顺序。", style = MaterialTheme.typography.bodyMedium)
        }
        else -> {
            FeatureSwitchCard("启用首页侧屏", model.value(S.ENABLE), !model.busy) {
                model.update(S.ENABLE, it)
            }
            sideSections.forEach { (id, title) ->
                OutlinedCard(
                    onClick = { navigate("${S.ROUTE}/$id") },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        title,
                        Modifier.padding(16.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ImmersivePage(model: SettingsModel, section: String, navigate: (String) -> Unit) {
    val slots =
        listOf(
            "wechat" to "微信",
            "contacts" to "通讯录",
            "discover" to "发现",
            "me" to "我",
            "chat" to "聊天背景",
        )
    val title = slots.firstOrNull { it.first == section }?.second
    Text(title ?: I.TITLE, style = MaterialTheme.typography.headlineSmall)
    if (title == null) {
        FeatureSwitchCard("启用四页沉浸", model.value(I.ENABLE), !model.busy) {
            model.update(I.ENABLE, it)
        }
        slots.forEach { (id, name) ->
            OutlinedCard(
                onClick = { navigate("${I.ROUTE}/$id") },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(name, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
            }
        }
    } else {
        @Suppress("UNCHECKED_CAST")
        val media = I.BY_SOURCE_KEY.getValue(section) as SettingKey<String>
        @Suppress("UNCHECKED_CAST")
        val opacity = I.BY_SOURCE_KEY.getValue("${section}_opacity") as SettingKey<String>
        SideMedia(model, media, "$title 背景")
        SideFloat(model, opacity, "背景不透明度", .1f..1f)
    }
}

@Suppress("UNCHECKED_CAST")
private fun <T> sideKey(name: String) = S.BY_SOURCE_KEY.getValue(name) as SettingKey<T>

@Composable
private fun SideSwitch(model: SettingsModel, key: SettingKey<Boolean>, title: String) =
    PaymentSwitchRow(title, model.value(key), !model.busy) { model.update(key, it) }

@Composable
private fun SideFloat(
    model: SettingsModel,
    key: SettingKey<String>,
    title: String,
    range: ClosedFloatingPointRange<Float>,
) {
    val value = model.value(key).toFloatOrNull()?.coerceIn(range) ?: range.endInclusive
    Text("$title：${(value * 100).toInt() / 100f}")
    Slider(
        value,
        { model.update(key, (kotlin.math.round(it * 100) / 100).toString(), deferred = true) },
        valueRange = range,
        enabled = !model.busy,
        onValueChangeFinished = model::flushEdits,
    )
}

@Composable
private fun SideInt(
    model: SettingsModel,
    key: SettingKey<Int>,
    title: String,
    range: IntRange,
    unit: String,
) {
    val value = model.value(key)
    Text("$title：$value$unit")
    Slider(
        value.toFloat(),
        { model.update(key, it.toInt().coerceIn(range), deferred = true) },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        enabled = !model.busy,
        onValueChangeFinished = model::flushEdits,
    )
}

@Composable
private fun SideText(model: SettingsModel, key: SettingKey<String>, title: String) {
    var open by remember { mutableStateOf(false) }
    OutlinedCard(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title)
            Text(model.value(key), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (open) {
        var draft by remember { mutableStateOf(model.value(key)) }
        NiceAlertDialog(
            purpose = DialogPurpose.Edit,
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                OutlinedTextField(
                    draft,
                    { draft = S.limitSignature(it) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                NiceDialogButton(
                    onClick = {
                        model.update(key, draft)
                        open = false
                    }
                ) {
                    Text("确定")
                }
            },
            dismissButton = { NiceDialogButton(secondary = true, onClick = { open = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun SideMedia(
    model: SettingsModel,
    key: SettingKey<String>,
    title: String,
    video: Boolean = false,
) {
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) model.importHomeMedia(key, uri, video)
        }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(if (model.value(key).isEmpty()) "未选择" else "已选择")
            Row {
                TextButton(
                    onClick = {
                        picker.launch(
                            if (video) arrayOf("image/*", "video/*") else arrayOf("image/*")
                        )
                    },
                    enabled = !model.busy,
                ) {
                    Text("选择文件")
                }
                if (model.value(key).isNotEmpty())
                    TextButton(onClick = { model.update(key, "") }, enabled = !model.busy) {
                        Text("移除")
                    }
            }
        }
    }
}

@Composable
private fun SideCity(model: SettingsModel) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("设置城市") }
    if (!open) return
    var query by remember { mutableStateOf("") }
    DisposableEffect(model) { onDispose { model.cancelHomeCities() } }
    NiceAlertDialog(
        purpose = DialogPurpose.Choose,
        onDismissRequest = { open = false },
        title = { Text("选择城市") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    query,
                    { query = it.take(80) },
                    label = { Text("城市名称、拼音或英文") },
                    singleLine = true,
                )
                TextButton(
                    onClick = { model.searchHomeCities(query) },
                    enabled = query.isNotBlank() && !model.homeCitiesLoading,
                ) {
                    Text("搜索")
                }
                if (model.homeCitiesLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                model.homeCities.forEach { city ->
                    TextButton(
                        onClick = {
                            model.update(S.WEATHER_CITY, city.name, deferred = true)
                            model.update(S.WEATHER_LAT, city.latitude.toString(), deferred = true)
                            model.update(S.WEATHER_LON, city.longitude.toString())
                            open = false
                        },
                        enabled = !model.busy,
                    ) {
                        Text(city.name)
                    }
                }
            }
        },
        confirmButton = { NiceDialogButton(onClick = { open = false }) { Text("关闭") } },
    )
}
