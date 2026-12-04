package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.DpiSettings as S

/** Uses the outer Nice page/scroll/theme; disabling hides the editor without clearing the saved DPI. */
@Composable
internal fun DpiPage(model: SettingsModel) {
    val enabled = model.value(S.ENABLED)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
        MonitorSwitchRow(S.TITLE, enabled, !model.busy) { model.update(S.ENABLED, it) }
        Text("开启、修改数值或关闭后，均须完整重启微信（包括小程序、网页等子进程）生效。仅影响微信，不修改系统 DPI。",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        if (!enabled) return@Column
        val saved = model.value(S.DPI)
        var draft by rememberSaveable(saved) { mutableStateOf(saved.toString()) }
        val number = draft.toIntOrNull()
        val valid = number != null && number in S.MIN..S.MAX
        OutlinedTextField(value = draft, onValueChange = { draft = it.take(4) },
            modifier = Modifier.fillMaxWidth(), enabled = !model.busy, singleLine = true,
            label = { Text("逻辑 DPI") }, isError = !valid,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            supportingText = { Text("${S.MIN}～${S.MAX}；当前保存 $saved。数值越大，界面通常越大。") })
        Button(enabled = !model.busy && valid && number != saved,
            onClick = { number?.let { model.update(S.DPI, it) } }) { Text("保存数值") }
        Text("原生页面、弹窗、浮窗及受支持显示子进程使用此密度；网页固定像素内容及隔离渲染进程不保证同比缩放。",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}
