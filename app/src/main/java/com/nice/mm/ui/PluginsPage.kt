package com.nice.mm.ui
import android.os.Bundle
import android.os.Build
import android.app.ActivityOptions
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.ScriptPluginSettings

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PluginsPage(model: SettingsModel, modifier: Modifier = Modifier) {
    val enabled = model.value(ScriptPluginSettings.ENABLED)
    val selected = ScriptPluginSettings.selected(model.value(ScriptPluginSettings.SELECTED))
    @Suppress("DEPRECATION")
    val byId = model.pluginSnapshot.getParcelableArrayList<Bundle>("plugins").orEmpty().associateBy { it.getString("id", "") }
    val plugins = ScriptPluginSettings.displayOrder(model.value(ScriptPluginSettings.ORDER), byId.keys).mapNotNull(byId::get)
    var deleting by remember { mutableStateOf<Bundle?>(null) }
    val context = LocalContext.current
    val share = model.pluginShare
    LaunchedEffect(share) {
        if (share != null) {
            val options = ActivityOptions.makeBasic().apply {
                if (Build.VERSION.SDK_INT >= 36) setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE)
                else if (Build.VERSION.SDK_INT >= 34) {
                    @Suppress("DEPRECATION")
                    setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                }
            }
            val success = runCatching { share.send(context, 0, null, null, null, null, options.toBundle()) }.isSuccess
            model.pluginShareConsumed(success)
        }
    }
    deleting?.let { plugin ->
        val id = plugin.getString("id", "")
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除插件") },
            text = { Text("删除“${plugin.getString("name", id)}”及其目录中的全部文件？插件将先停用，删除后无法撤销。") },
            confirmButton = { TextButton(onClick = { deleting = null; model.deletePlugin(id) }) { Text("删除") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } }
        )
    }
    DisposableEffect(model) {
        model.pluginsVisible(true)
        onDispose { model.pluginsVisible(false) }
    }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("脚本插件", style = MaterialTheme.typography.headlineSmall) }
        item {
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PluginSwitch("启用脚本插件", enabled, !model.busy && !model.pluginBusy) { model.update(ScriptPluginSettings.ENABLED, it) }
                    Text("目录：Android/media/com.tencent.mm/Nice/脚本插件/", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            if (model.pluginBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            val state = model.pluginSnapshot.getString("state", "WAITING")
            if (state != "READY") Text(when (state) {
                "DISABLED" -> "脚本插件未运行，请检查开关、微信版本及运行日志。"
                "DIRECTORY_FAILED" -> "目录读取失败，保留上次列表；请检查目录与文件格式。"
                else -> "等待微信端插件状态。"
            }, style = MaterialTheme.typography.bodySmall)
            else if (plugins.isEmpty()) Text("目录中暂无插件。每个插件使用独立目录，包含 main.java 和可选的 info.prop。")
        }
        itemsIndexed(plugins, key = { _, plugin -> plugin.getString("id", "") }) { index, plugin ->
            val id = plugin.getString("id", "")
            val checked = id in selected
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PluginSwitch(plugin.getString("name", id), checked, enabled && !model.busy && !model.pluginBusy) { model.setPluginSelected(id, it) }
                    Text(listOf(plugin.getString("version", ""), plugin.getString("author", "")).filter(String::isNotBlank).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    val description = plugin.getString("description", "")
                    if (description.isNotBlank()) Text(description, style = MaterialTheme.typography.bodyMedium)
                    Text("微信最近反馈：" + pluginState(plugin.getString("state", "STOPPED")), style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (enabled && checked && plugin.getBoolean("canOpenSettings")) {
                            TextButton(enabled = !model.busy && !model.pluginBusy, onClick = { model.openPluginSettings(id) }) { Text("插件设置") }
                        }
                        if (index > 0) TextButton(enabled = !model.busy && !model.pluginBusy, onClick = { model.movePlugin(id, -1) }) { Text("上移") }
                        if (index < plugins.lastIndex) TextButton(enabled = !model.busy && !model.pluginBusy, onClick = { model.movePlugin(id, 1) }) { Text("下移") }
                        TextButton(enabled = !model.busy && !model.pluginBusy, onClick = { deleting = plugin }) { Text("删除") }
                        TextButton(enabled = !model.busy && !model.pluginBusy && plugin.getString("state") != "MISSING", onClick = { model.sharePlugin(id) }) { Text("分享") }
                    }
                }
            }
        }
    }
}
@Composable
private fun PluginSwitch(title: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f)); Switch(checked = checked, onCheckedChange = change, enabled = enabled)
    }
}
private fun pluginState(state: String): String = when (state) {
    "RUNNING" -> "运行中"; "STARTING" -> "正在启动"; "STOPPING" -> "正在停止并清理"
    "STOPPED", "CLOSED" -> "已停止"; "TIMEOUT" -> "执行超时，正在终止"
    "OVERLOADED" -> "事件积压，正在终止"; "CAPACITY" -> "已达同时运行上限（4个）"
    "MISSING" -> "插件文件缺失"; "CONNECTION_FAILED" -> "脚本进程连接失败"
    "UNAVAILABLE" -> "平台尚未就绪，请查看运行日志"
    "PL_MODE_UNSUPPORTED" -> "PL 兼容脚本仅支持微信主进程的 host/API 2"
    else -> "运行失败或进程退出"
}
