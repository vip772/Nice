package com.nice.mm.ui

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nice.mm.SettingsModel

@Composable
internal fun HomePage(model: SettingsModel, modifier: Modifier) {
    val data = model.diagnostics
    fun value(key: String) = data.getString(key) ?: "尚未读取"
    Page(modifier) {
        Text("Nice", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary)
        Text("花开花落，道尽无数岁月沧桑！", style = MaterialTheme.typography.titleMedium)
        DetailCard("框架信息") {
            Text("状态：${value("state")}")
            Text("框架：${value("framework")} ${value("frameworkVersion")}")
            Text("框架版本码：${value("frameworkCode")}")
            Text("API：${value("api")} · 属性：${value("properties")}")
        }
        DetailCard("宿主信息") {
            for ((label, key) in listOf("应用" to "hostName", "包名" to "hostPackage",
                "版本" to "hostVersion", "版本码" to "hostCode", "进程" to "process",
                "UID" to "uid", "最低 SDK" to "minSdk", "目标 SDK" to "targetSdk",
                "架构" to "abi", "Android" to "android", "系统 SDK" to "sdk")) {
                Text("$label：${value(key)}", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
