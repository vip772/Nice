package com.nice.mm.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.nice.mm.SettingsModel

/** Uses native reply payload semantics rather than exposing storage references. */
@Composable
internal fun PaymentReplyContent(mode: Int, current: String, model: SettingsModel, save: (String) -> Unit) {
    if (mode in 3..7) {
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) model.importReplyMedia(uri, mode, save)
        }
        val mime = when (mode) { 3, 6 -> "image/*"; 4 -> "audio/*"; 5 -> "video/*"; else -> "*/*" }
        OutlinedButton(enabled = !model.busy, modifier = Modifier.fillMaxWidth(), onClick = { picker.launch(arrayOf(mime)) }) {
            Text("选择${paymentReplyModes[mode]}" + if (current.isNotBlank()) " · 已配置" else "")
        }
    } else if (mode == 9) {
        var show by rememberSaveable { mutableStateOf(false) }
        var value by rememberSaveable(current) { mutableStateOf(current) }
        OutlinedButton(onClick = { show = true }, enabled = !model.busy, modifier = Modifier.fillMaxWidth()) { Text("配置收藏条目") }
        if (show) NiceAlertDialog(purpose = DialogPurpose.Edit, onDismissRequest = { show = false }, title = { Text("收藏条目编号") },
            text = { OutlinedTextField(value, { if (it.length <= 19 && it.all(Char::isDigit)) value = it },
                label = { Text("微信本地收藏编号（尚未接入收藏列表选择）") }) },
            confirmButton = { NiceDialogButton(enabled = value.toLongOrNull()?.let { it > 0 } == true, onClick = { save(value); show = false }) { Text("保存") } },
            dismissButton = { NiceDialogButton(secondary = true, onClick = { show = false }) { Text("取消") } })
    } else if (mode in 1..2 || mode == 8) {
        var value by rememberSaveable(mode, current) { mutableStateOf(current) }
        OutlinedTextField(value, { if (it.length <= 32768) value = it }, modifier = Modifier.fillMaxWidth(),
            enabled = !model.busy, label = { Text(if (mode == 8) "XML内容" else "回复文字") })
        if (value != current) TextButton(enabled = !model.busy, onClick = { save(value) }) { Text("保存内容") }
    }
}
