package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.AutoCacheSettings
import com.nice.mm.core.feature.AutoMergeSettings
import com.nice.mm.core.feature.AutoOriginalImageSettings
import com.nice.mm.core.feature.AutoViewOriginalSettings

internal val MediaFeatureRoutes = setOf(AutoCacheSettings.ROUTE, AutoOriginalImageSettings.ROUTE, AutoMergeSettings.ROUTE, AutoViewOriginalSettings.ROUTE)
private val mediaTitles = listOf(
    AutoCacheSettings.ROUTE to "自动缓存", AutoOriginalImageSettings.ROUTE to "自动勾选原图",
    AutoMergeSettings.ROUTE to "自动勾选合并", AutoViewOriginalSettings.ROUTE to "自动查看原图")

@Composable
internal fun MediaFeatureCards(navigate: (String) -> Unit) {
    mediaTitles.forEach { (route, title) ->
        OutlinedCard(onClick = { navigate(route) }, modifier = Modifier.fillMaxWidth()) {
            Text(title, modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
internal fun MediaFeaturePage(model: SettingsModel, route: String, navigate: (String) -> Unit) {
    when (route) {
        AutoCacheSettings.ROUTE -> {
            Text("自动缓存", style = MaterialTheme.typography.headlineSmall)
            PaymentSwitchRow("启用自动缓存", model.value(AutoCacheSettings.ENABLED), !model.busy) { model.update(AutoCacheSettings.ENABLED, it) }
            var choose by rememberSaveable { mutableStateOf(false) }
            val modes = listOf("图片和视频" to AutoCacheSettings.TYPE_MEDIA, "图片、视频和 PDF" to AutoCacheSettings.TYPE_MEDIA_PDF, "图片、视频和所有文件" to AutoCacheSettings.TYPE_ALL)
            OutlinedButton(onClick = { choose = true }, enabled = !model.busy, modifier = Modifier.fillMaxWidth()) {
                Text("缓存类型：" + modes.first { it.second == model.value(AutoCacheSettings.TYPE) }.first)
            }
            if (choose) AlertDialog(onDismissRequest = { choose = false }, title = { Text("缓存类型") }, text = {
                Column { modes.forEach { (label, value) ->
                    TextButton(onClick = { model.update(AutoCacheSettings.TYPE, value); choose = false }, modifier = Modifier.fillMaxWidth()) { Text(label) }
                } }
            }, confirmButton = { TextButton(onClick = { choose = false }) { Text("取消") } })
            val selected = model.value(AutoCacheSettings.CHATS)
            OutlinedCard(onClick = { navigate(AutoCacheSettings.ROUTE + "/chats") }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("适用聊天", style = MaterialTheme.typography.titleMedium)
                    Text(if (selected.isEmpty()) "全部聊天" else "已选择 ${selected.split('|').size} 个聊天")
                }
            }
        }
        AutoCacheSettings.ROUTE + "/chats" -> PaymentContactSelection(
            model, AutoCacheSettings.CHATS.id(), model.value(AutoCacheSettings.CHATS),
            dismiss = { navigate(AutoCacheSettings.ROUTE) }, title = "适用聊天（不选表示全部）", selectionKey = AutoCacheSettings.CHATS
        ) { model.update(AutoCacheSettings.CHATS, it); navigate(AutoCacheSettings.ROUTE) }
        AutoOriginalImageSettings.ROUTE -> {
            Text("自动勾选原图", style = MaterialTheme.typography.headlineSmall)
            PaymentSwitchRow("启用自动勾选原图", model.value(AutoOriginalImageSettings.ENABLED), !model.busy) { model.update(AutoOriginalImageSettings.ENABLED, it) }
        }
        AutoMergeSettings.ROUTE -> {
            Text("自动勾选合并", style = MaterialTheme.typography.headlineSmall)
            PaymentSwitchRow("启用自动勾选合并", model.value(AutoMergeSettings.ENABLED), !model.busy) { model.update(AutoMergeSettings.ENABLED, it) }
        }
        AutoViewOriginalSettings.ROUTE -> {
            Text("自动查看原图", style = MaterialTheme.typography.headlineSmall)
            PaymentSwitchRow("启用自动查看原图", model.value(AutoViewOriginalSettings.ENABLED), !model.busy) { model.update(AutoViewOriginalSettings.ENABLED, it) }
        }
        else -> Text("该功能入口不可用")
    }
}