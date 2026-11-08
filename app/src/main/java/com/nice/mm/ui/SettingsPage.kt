package com.nice.mm.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel

@Composable
internal fun SettingsPage(model: SettingsModel, logs: () -> Unit, modifier: Modifier) {
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
        it?.let(model::export)
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::restore) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    Page(modifier) {
        Text("设置", style = MaterialTheme.typography.headlineLarge)
        DetailCard("配置") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { export.launch("Nice-backup.nice") },
                    modifier = Modifier.weight(1f),
                    enabled = !model.busy
                ) { Text("导出配置") }
                OutlinedButton(
                    onClick = { confirm = true },
                    modifier = Modifier.weight(1f),
                    enabled = !model.busy
                ) { Text("导入配置") }
            }
            if (model.message.isNotBlank()) Text(model.message, style = MaterialTheme.typography.bodySmall)
        }
        Card(Modifier.fillMaxWidth().clickable(onClick = logs)) { Text("运行日志", Modifier.padding(20.dp)) }
        Card(Modifier.fillMaxWidth()) { Text("作者：浪浪", Modifier.padding(20.dp)) }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("导入配置？") }, text = { Text("校验通过后替换配置；已删除的历史选项不会恢复。") },
        confirmButton = { TextButton(onClick = { confirm = false; restore.launch(arrayOf("*/*")) }) { Text("选择文件") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } })
}
