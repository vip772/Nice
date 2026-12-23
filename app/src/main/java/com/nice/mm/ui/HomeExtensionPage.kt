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
import com.nice.mm.core.feature.HomeExtensionSettings as S

private val homeSections = listOf("calendar" to "日历", "contacts" to "快捷联系人", "photo" to "照片与视频", "weather" to "天气", "music" to "音乐")

@Composable
internal fun HomeExtensionPage(model: SettingsModel, section: String, navigate: (String) -> Unit) {
    Text(if (section.isEmpty()) S.TITLE else homeSections.firstOrNull { it.first == section }?.second ?: "显示顺序",
        style = MaterialTheme.typography.headlineSmall)
    when (section) {
        "calendar" -> {
            HomeSwitch(model, S.CALENDAR, "显示日历")
            HomeText(model, S.GREETING, "问候语", 120)
            HomeMedia(model, S.HOME_CALENDAR_BACKGROUND, "日历背景")
            HomeSlider(model, S.CALENDAR_ALPHA, "日历不透明度", 0..100, "%")
            HomeSwitch(model, S.CALENDAR_EFFECT, "当天动态特效")
            PaymentChoiceRow("特效样式", model.value(S.CALENDAR_EFFECT_STYLE), listOf("霓彩流光", "双轨彗星", "星芒脉冲"), !model.busy) {
                model.update(S.CALENDAR_EFFECT_STYLE, it)
            }
        }
        "contacts" -> {
            HomeSwitch(model, S.RECENT, "显示最近会话")
            HomeSwitch(model, S.FAVORITES, "使用指定联系人")
            OutlinedButton(onClick = { navigate("${S.ROUTE}/contacts/select") }, modifier = Modifier.fillMaxWidth()) {
                Text("选择联系人（${S.favorites(model.value(S.FAVORITE_IDS)).size}/8）")
            }
            HomeSlider(model, S.RECENT_ALPHA, "卡片不透明度", 0..100, "%")
            HomeSwitch(model, S.AVATAR_ORBIT, "头像环绕特效")
            GradientEditor(model, S.ORBIT_COLOR, "环绕颜色")
            HomeSlider(model, S.ORBIT_SIZE, "光点直径", 2..10, "dp")
            HomeSlider(model, S.ORBIT_GAP, "环绕间距", 2..12, "dp")
        }
        "photo" -> {
            HomeSwitch(model, S.PHOTO, "显示照片或视频")
            HomeMedia(model, S.HOME_EXTENSION_PHOTO, "首页照片或视频", video = true)
            HomeSlider(model, S.PHOTO_WIDTH, "显示宽度", 30..100, "%")
            HomeSlider(model, S.PHOTO_HEIGHT, "显示高度", 80..500, "dp")
            HomeSlider(model, S.PHOTO_ALPHA, "不透明度", 0..100, "%")
            Text("图片可在微信首页长按后拖动、双指缩放。", style = MaterialTheme.typography.bodyMedium)
        }
        "weather" -> {
            HomeSwitch(model, S.WEATHER, "显示天气")
            HomeSwitch(model, S.WEATHER_SEVEN_DAY, "七日预报")
            Text("当前城市：${model.value(S.WEATHER_CITY).ifBlank { "在微信首页点击定位" }}")
            Text("在首页天气卡片定位，或搜索选择城市。", style = MaterialTheme.typography.bodyMedium)
            HomeCity(model)
            HomeSlider(model, S.WEATHER_ALPHA, "卡片不透明度", 0..100, "%")
        }
        "music" -> {
            HomeSwitch(model, S.MUSIC, "显示音乐")
            PaymentChoiceRow("播放器样式", model.value(S.MUSIC_STYLE) - 1, listOf("经典播放器", "律动播放器", "唱片播放器"), !model.busy) {
                model.update(S.MUSIC_STYLE, it + 1)
            }
            HomeSlider(model, S.MUSIC_ALPHA, "卡片不透明度", 0..100, "%")
            HomeMedia(model, S.HOME_MUSIC_AVATAR, "律动播放器头像")
            HomeMedia(model, S.HOME_MUSIC_THREE_AVATAR, "唱片播放器头像")
            HomeMedia(model, S.HOME_MUSIC_STYLE2_BACKGROUND, "律动播放器背景")
            HomeSlider(model, S.MUSIC_STYLE_TWO_HEIGHT, "律动卡片高度", 80..500, "dp")
            GradientEditor(model, S.MUSIC_LYRIC_COLOR, "悬浮歌词颜色")
            HomeSlider(model, S.MUSIC_LYRIC_ALPHA, "悬浮歌词不透明度", 0..100, "%")
            Text("在微信首页音乐卡片中搜索、播放、收藏、切换音质和设置定时。悬浮歌词需要微信的悬浮窗权限。",
                style = MaterialTheme.typography.bodyMedium)
        }
        "order" -> HomeOrder(model)
        else -> {
            FeatureSwitchCard("启用首页扩展", model.value(S.ENABLED), !model.busy) {
                model.update(S.ENABLED, it)
            }
            Text("显示在微信首页会话列表顶部。", style = MaterialTheme.typography.bodyMedium)
            homeSections.forEach { (id, title) ->
                OutlinedCard(onClick = { navigate("${S.ROUTE}/$id") }, modifier = Modifier.fillMaxWidth()) {
                    Text(title, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                }
            }
            OutlinedButton(onClick = { navigate("${S.ROUTE}/order") }, modifier = Modifier.fillMaxWidth()) { Text("显示顺序") }
        }
    }
}

@Composable
private fun HomeSwitch(model: SettingsModel, key: SettingKey<Boolean>, title: String) =
    PaymentSwitchRow(title, model.value(key), !model.busy) { model.update(key, it) }

@Composable
private fun HomeSlider(model: SettingsModel, key: SettingKey<Int>, title: String, range: IntRange, unit: String) {
    val value = model.value(key)
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("$title：$value$unit")
            Slider(value = value.toFloat(), valueRange = range.first.toFloat()..range.last.toFloat(), enabled = !model.busy,
                onValueChange = { model.update(key, it.toInt().coerceIn(range), deferred = true) },
                onValueChangeFinished = model::flushEdits)
        }
    }
}

@Composable
private fun HomeText(model: SettingsModel, key: SettingKey<String>, title: String, maximum: Int) {
    var editing by remember { mutableStateOf(false) }
    OutlinedCard(onClick = { editing = true }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(model.value(key).ifEmpty { "未设置" }, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (editing) {
        var draft by remember { mutableStateOf(model.value(key)) }
        NiceAlertDialog(purpose = DialogPurpose.Edit, onDismissRequest = { editing = false }, title = { Text(title) },
            text = { OutlinedTextField(draft, { draft = it.take(maximum) }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { NiceDialogButton(onClick = { model.update(key, draft); editing = false }) { Text("确定") } },
            dismissButton = { NiceDialogButton(secondary = true, onClick = { editing = false }) { Text("取消") } })
    }
}

@Composable
private fun HomeMedia(model: SettingsModel, key: SettingKey<String>, title: String, video: Boolean = false) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.importHomeMedia(key, uri, video)
    }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(if (model.value(key).isEmpty()) "未选择" else "已选择", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = { picker.launch(if (video) arrayOf("image/*", "video/*") else arrayOf("image/*")) }, enabled = !model.busy) { Text("选择文件") }
                if (model.value(key).isNotEmpty()) TextButton(onClick = { model.update(key, "") }, enabled = !model.busy) { Text("移除") }
            }
        }
    }
}

@Composable
private fun HomeCity(model: SettingsModel) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("设置城市") }
    if (!open) return
    var query by remember { mutableStateOf("") }
    DisposableEffect(model) { onDispose { model.cancelHomeCities() } }
    NiceAlertDialog(purpose = DialogPurpose.Choose, onDismissRequest = { open = false }, title = { Text("选择城市") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(query, { query = it.take(80) }, label = { Text("城市名称、拼音或英文") }, singleLine = true)
            TextButton(onClick = { model.searchHomeCities(query) }, enabled = query.isNotBlank() && !model.homeCitiesLoading) { Text("搜索") }
            if (model.homeCitiesLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
            model.homeCities.forEach { city ->
                TextButton(onClick = {
                    model.update(S.WEATHER_CITY, city.name, deferred = true)
                    model.update(S.WEATHER_LAT, city.latitude.toString(), deferred = true)
                    model.update(S.WEATHER_LON, city.longitude.toString())
                    open = false
                }, enabled = !model.busy) { Text(city.name) }
            }
        }
    }, confirmButton = { NiceDialogButton(onClick = { open = false }) { Text("关闭") } })
}

@Composable
private fun HomeOrder(model: SettingsModel) {
    val order = (model.value(S.ORDER).split(',').filter { id -> homeSections.any { it.first == id } } + homeSections.map { it.first }).distinct()
    order.forEachIndexed { index, id ->
        OutlinedCard(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(homeSections.first { it.first == id }.second, Modifier.weight(1f))
                fun move(delta: Int) {
                    val next = order.toMutableList()
                    java.util.Collections.swap(next, index, index + delta)
                    model.update(S.ORDER, next.joinToString(","))
                }
                if (index > 0) TextButton(onClick = { move(-1) }, enabled = !model.busy) { Text("上移") }
                if (index < order.lastIndex) TextButton(onClick = { move(1) }, enabled = !model.busy) { Text("下移") }
            }
        }
    }
}

@Composable
internal fun HomeContactSelection(model: SettingsModel, navigate: (String) -> Unit, modifier: Modifier) {
    PaymentContactSelection(model, S.FAVORITE_IDS.id(), model.value(S.FAVORITE_IDS).replace(',', '|'),
        dismiss = { navigate("${S.ROUTE}/contacts") }, modifier = modifier,
        title = "首页联系人（最多8位）", selectionKey = S.CONTACT_SELECTION) { selected ->
        model.update(S.FAVORITE_IDS, selected.replace('|', ','))
        navigate("${S.ROUTE}/contacts")
    }
}
