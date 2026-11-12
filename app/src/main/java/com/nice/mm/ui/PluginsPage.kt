package com.nice.mm.ui
import android.os.Bundle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.ScriptPluginSettings

@Composable
internal fun PluginsPage(model: SettingsModel, modifier: Modifier = Modifier) {
    val enabled = model.value(ScriptPluginSettings.ENABLED)
    val selected = ScriptPluginSettings.selected(model.value(ScriptPluginSettings.SELECTED))
    @Suppress("DEPRECATION")
    val plugins = model.pluginSnapshot.getParcelableArrayList<Bundle>("plugins").orEmpty()
    DisposableEffect(model) {
        model.pluginsVisible(true)
        onDispose { model.pluginsVisible(false) }
    }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("脚本插件", style = MaterialTheme.typography.headlineSmall) }
        item {
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PluginSwitch("启用脚本插件", enabled, !model.busy) { model.update(ScriptPluginSettings.ENABLED, it) }
                    PluginSwitch("启动微信时加载已选插件", model.value(ScriptPluginSettings.RUN_ON_START), !model.busy) { model.update(ScriptPluginSettings.RUN_ON_START, it) }
                    Text("开关默认关闭，勾选插件后会加载。启动加载关闭时，重启微信后需手动加载。", style = MaterialTheme.typography.bodySmall)
                    Text("目录：Android/media/com.tencent.mm/Nice/脚本插件/", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = !model.pluginBusy, onClick = { model.pluginRequest() }) { Text("刷新列表与状态") }
                Button(enabled = enabled && !model.pluginBusy, onClick = { model.pluginRequest(5) }) { Text("加载已选") }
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
        items(plugins, key = { it.getString("id", "") }) { plugin ->
            val id = plugin.getString("id", "")
            val checked = id in selected
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PluginSwitch(plugin.getString("name", id), checked, enabled && !model.busy) { model.setPluginSelected(id, it) }
                    Text(listOf(plugin.getString("version", ""), plugin.getString("author", "")).filter(String::isNotBlank).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    val description = plugin.getString("description", "")
                    if (description.isNotBlank()) Text(description, style = MaterialTheme.typography.bodyMedium)
                    Text("微信最近反馈：" + pluginState(plugin.getString("state", "STOPPED")), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(enabled = enabled && checked && !model.pluginBusy, onClick = { model.pluginRequest(2, id) }) { Text("加载") }
                        TextButton(enabled = enabled && checked && !model.pluginBusy, onClick = { model.pluginRequest(4, id) }) { Text("重载") }
                        TextButton(enabled = enabled && checked && !model.pluginBusy, onClick = { model.pluginRequest(3, id) }) { Text("卸载") }
                    }
                }
            }
        }
        item { Text("基础脚本支持加载、卸载、消息与页面恢复回调及 toast 提示；暂不兼容旧插件的任意 Hook、宿主反射、文件、网络和 Dex/So API。脚本文件需单独保留，设置备份只包含开关与插件选择。", style = MaterialTheme.typography.bodySmall) }
    }
}
@Composable
private fun PluginSwitch(title: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f)); Switch(checked = checked, onCheckedChange = change, enabled = enabled)
    }
}
private fun pluginState(state: String): String = when (state) {
    "RUNNING" -> "运行中"; "STARTING" -> "正在加载"; "STOPPING" -> "正在卸载"
    "STOPPED", "CLOSED" -> "已卸载"; "TIMEOUT" -> "执行超时，正在终止"
    "OVERLOADED" -> "事件积压，正在终止"; "CAPACITY" -> "已达同时运行上限（4个）"
    "MISSING" -> "插件文件缺失"; "CONNECTION_FAILED" -> "脚本进程连接失败"
    else -> "运行失败或进程退出"
}
