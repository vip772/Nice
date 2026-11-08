package com.nice.mm.ui

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nice.mm.SettingsModel

@Composable
internal fun LogPage(model: SettingsModel, back: () -> Unit, modifier: Modifier) {
    val lines = model.diagnostics.getStringArrayList("logs").orEmpty()
    Page(modifier) {
        TextButton(onClick = back) { Text("返回设置") }
        Text("运行日志", style = MaterialTheme.typography.headlineLarge)
        Text("仅记录模块加载状态与功能错误原因，最多保存 64 条。", style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = model::reload, enabled = !model.busy) { Text("刷新日志") }
        if (lines.isEmpty()) Text("暂无记录")
        lines.asReversed().forEach { line -> Text(line, style = MaterialTheme.typography.bodySmall) }
    }
}
