package com.nice.mm.ui


import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel


@Composable
internal fun LogPage(model: SettingsModel, modifier: Modifier) {
    val export = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri -> uri?.let(model::exportLogs) }
    val lines = model.diagnostics.getStringArrayList("logs").orEmpty()

    Page(modifier) {
        Text("运行日志", style = MaterialTheme.typography.headlineLarge)
        if (model.message.isNotBlank()) Text(model.message, style = MaterialTheme.typography.bodyMedium)
        if (model.diagnosticsUnavailable) {
            Text("运行状态暂不可用，以下保留最近反馈，请稍后刷新。", style = MaterialTheme.typography.bodyMedium)
        }
        ListItem(
            headlineContent = { Text("开启日志") },
            trailingContent = {
                Switch(
                    checked = model.loggingEnabled,
                    onCheckedChange = model::updateLoggingEnabled,
                    enabled = !model.busy
                )
            }
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = model::reload, enabled = !model.busy, modifier = Modifier.fillMaxWidth()) {
                Text("刷新日志")
            }
            OutlinedButton(onClick = model::clearLogs, enabled = !model.busy, modifier = Modifier.fillMaxWidth()) {
                Text("清空日志")
            }
            OutlinedButton(
                onClick = { export.launch("Nice-logs.txt") },
                enabled = !model.busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("导出日志") }
        }
        DetailCard("功能运行状态") {
            for (feature in com.nice.mm.core.feature.FeatureDefinitions.all()) {
                val configured = if (feature.enabledIn(model.configuration)) "已开启" else "已关闭"
                val state = when (model.diagnostics.getString("feature." + feature.id())) {
                    "ENABLED" -> "已安装"
                    "DISABLED" -> "已停用"
                    "FAILED" -> "安装或清理失败"
                    "WAITING" -> "等待微信账户或数据库就绪"
                    "UNSUPPORTED" -> "当前微信版本或进程不支持"
                    "STARTING" -> "正在安装"
                    "STOPPING" -> "正在关闭"
                    else -> "等待微信运行反馈"
                }
                Text("${feature.title()}：配置$configured · 微信最近反馈：$state",
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (lines.isEmpty()) Text("暂无记录")
        lines.asReversed().forEach { line -> Text(line, style = MaterialTheme.typography.bodySmall) }
    }
}
