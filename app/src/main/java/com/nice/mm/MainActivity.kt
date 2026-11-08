package com.nice.mm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.nice.mm.core.config.ConfigSchema
import com.nice.mm.ui.theme.NiceTheme

class MainActivity : ComponentActivity() {
    private val model: SettingsModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { NiceTheme { NiceHome(model) } }
    }
}

@Composable
private fun NiceHome(model: SettingsModel) {
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
        it?.let(model::export)
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(model::restore)
    }
    var confirmReset by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf(false) }
    Scaffold { insets ->
        Column(Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Nice", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary)
            Text("简洁有序，轻盈运行", style = MaterialTheme.typography.titleMedium)
            InfoCard("框架 · API 102", "仅作用于微信主进程。需要在支持 API 102 的框架中启用并选择微信作用域。基础框架已通过实机验收。具体功能的支持版本与生效时机见下方说明。")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ToggleRow("模块总开关", model.values[ConfigSchema.MODULE.id()] == true, model.healthy && !model.busy) {
                        model.update(ConfigSchema.MODULE.id(), it)
                    }
                    ToggleRow("安全模式", model.values[ConfigSchema.SAFE.id()] != false, model.healthy && !model.busy) {
                        model.update(ConfigSchema.SAFE.id(), it)
                    }
                    Text("安全模式停止所有已注册功能。配置读取失败会停用本次微信进程中的框架，修复配置后需重启微信。", style = MaterialTheme.typography.bodySmall)
                }
            }
            InfoCard("配置状态", model.message)
            InfoCard("宿主读取记录", model.hostStatus)
            TextButton(onClick = model::reload, enabled = !model.busy) { Text("刷新状态") }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("配置与备份", style = MaterialTheme.typography.titleMedium)
                    Text("恢复前完整校验；恢复后模块关闭且安全模式开启。当前仅备份设置，不包含图片附件。")
                    Button(onClick = { export.launch("Nice-backup.nice") }, enabled = model.healthy && !model.busy) { Text("导出备份") }
                    OutlinedButton(onClick = { confirmRestore = true }, enabled = model.healthy && !model.busy) { Text("恢复备份") }
                    TextButton(onClick = { confirmReset = true }, enabled = !model.busy) { Text("重置配置") }
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ToggleRow("微信前台保持亮屏", model.values[ConfigSchema.KEEP_SCREEN_ON.id()] == true, model.healthy && !model.busy) {
                        model.update(ConfigSchema.KEEP_SCREEN_ON.id(), it)
                    }
                    Text("支持微信 8.0.78（3180）主进程页面。需开启模块并关闭安全模式；开启后在微信切换页面或返回前台生效。离开页面或关闭功能后释放亮屏标记，保留微信原有亮屏设置。", style = MaterialTheme.typography.bodySmall)
                    Text("此开关随备份保存；其他微信版本自动跳过。持续亮屏会增加耗电。", style = MaterialTheme.typography.bodySmall)
                }
            }
            Text("Nice · com.nice.mm · 0.3.0", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (confirmReset) AlertDialog(onDismissRequest = { confirmReset = false },
        title = { Text("重置配置？") }, text = { Text("现有设置恢复默认值，模块关闭且安全模式开启。") },
        confirmButton = { TextButton(onClick = { confirmReset = false; model.reset() }) { Text("重置") } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("取消") } })
    if (confirmRestore) AlertDialog(onDismissRequest = { confirmRestore = false },
        title = { Text("恢复备份？") }, text = { Text("将替换参与备份的设置。恢复后需手动检查并开启模块。") },
        confirmButton = { TextButton(onClick = { confirmRestore = false; restore.launch(arrayOf("*/*")) }) { Text("选择备份") } },
        dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text("取消") } })
}

@Composable
private fun ToggleRow(title: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
