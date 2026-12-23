package com.nice.mm.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.license.OfflineLicenseVerifier
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale


@Composable
internal fun SettingsPage(model: SettingsModel, logs: () -> Unit, modifier: Modifier) {
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
        it?.let(model::export)
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::restore) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    Page(modifier) {
        Text("设置", style = MaterialTheme.typography.headlineLarge)
        if (model.licenseIsActive) LicenseStatusCard(model.licenseActivatedAt, model.licenseExpiresAt)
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
        Card(Modifier.fillMaxWidth()) { Text("作者：$NICE_AUTHOR", Modifier.padding(20.dp)) }
    }
    if (confirm) NiceAlertDialog(purpose = DialogPurpose.Destructive, onDismissRequest = { confirm = false },
        title = { Text("导入配置？") }, text = { Text("校验通过后替换配置；已删除的历史选项不会恢复。") },
        confirmButton = { NiceDialogButton(danger = true, onClick = { confirm = false; restore.launch(arrayOf("*/*")) }) { Text("选择文件") } },
        dismissButton = { NiceDialogButton(secondary = true, onClick = { confirm = false }) { Text("取消") } })
}

private val LicenseDateTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

@Composable
private fun LicenseStatusCard(activatedAt: Long, expiresAt: Long) {
    val zone = ZoneId.systemDefault()
    fun timestamp(millis: Long) = LicenseDateTime.format(Instant.ofEpochMilli(millis).atZone(zone))
    val success = if (MaterialTheme.colorScheme.surfaceContainerHighest.luminance() < .35f) {
        Color(0xFF81DBAB)
    } else {
        Color(0xFF12623F)
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("授权状态", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Icon(Icons.Outlined.CheckCircle, null, Modifier.size(20.dp), tint = success)
                Spacer(Modifier.width(6.dp))
                Text("激活成功", color = success, style = MaterialTheme.typography.titleSmall)
            }
            val activation = if (activatedAt > 0L) timestamp(activatedAt) else "未记录"
            Text("激活时间：$activation", style = MaterialTheme.typography.bodyMedium)
            val validity = if (expiresAt == OfflineLicenseVerifier.PERMANENT_EXPIRY) "永久有效"
                else "有效期至：${timestamp(expiresAt)}"
            Text(validity, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
