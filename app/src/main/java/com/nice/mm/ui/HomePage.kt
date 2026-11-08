package com.nice.mm.ui

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nice.mm.SettingsModel
import java.text.DateFormat
import java.util.Date

@Composable
internal fun HomePage(model: SettingsModel, modifier: Modifier) {
    val data = model.diagnostics
    fun value(key: String) = data.getString(key) ?: "尚未读取"
    Page(modifier) {
        Text("Nice", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary)
        Text("简洁有序，轻盈运行", style = MaterialTheme.typography.titleMedium)
        DetailCard("框架信息") {
            Text("状态：${value("state")}")
            Text("框架：${value("framework")} ${value("frameworkVersion")}")
            Text("框架版本码：${value("frameworkCode")}")
            Text("API：${value("api")} · 属性：${value("properties")}")
            val last = data.getLong("lastReport")
            Text(if (last > 0) "最近回报：${DateFormat.getDateTimeInstance().format(Date(last))}"
                else "启用 LSP 模块并重启微信后读取信息。", style = MaterialTheme.typography.bodySmall)
            Text("显示最近一次加载记录，不代表持续在线。", style = MaterialTheme.typography.bodySmall)
        }
        DetailCard("宿主信息") {
            for ((label, key) in listOf("应用" to "hostName", "包名" to "hostPackage",
                "版本" to "hostVersion", "版本码" to "hostCode", "进程" to "process",
                "UID" to "uid", "最低 SDK" to "minSdk", "目标 SDK" to "targetSdk",
                "架构" to "abi", "Android" to "android", "系统 SDK" to "sdk", "安装路径" to "source")) {
                Text("$label：${value(key)}", style = MaterialTheme.typography.bodyMedium)
            }
        }
        TextButton(onClick = model::reload, enabled = !model.busy) { Text("刷新信息") }
    }
}
