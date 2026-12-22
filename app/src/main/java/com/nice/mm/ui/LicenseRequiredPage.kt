package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel

@Composable
internal fun LicenseRequiredPage(model: SettingsModel, modifier: Modifier) {
    var code by remember { mutableStateOf("") }
    Page(modifier) {
        Text("Nice 授权", style = MaterialTheme.typography.headlineLarge)
        DetailCard("设备授权") {
            Text(when {
                !model.licenseChecked -> "正在检查授权状态…"
                model.licenseFailure == "EXPIRED" -> "授权已到期，请输入新的授权码。"
                model.licenseFailure == "UNAVAILABLE" -> "暂时无法验证授权，Nice 功能已停用。"
                else -> "请使用本机设备码申请授权。"
            })
            if (model.licenseDeviceId.isNotBlank()) {
                Text("设备码", style = MaterialTheme.typography.titleSmall)
                SelectionContainer { Text(model.licenseDeviceId, fontFamily = FontFamily.Monospace) }
            }
            OutlinedTextField(
                value = code, onValueChange = { if (it.length <= 1400) code = it },
                modifier = Modifier.fillMaxWidth(), label = { Text("授权码") },
                minLines = 3, maxLines = 5, singleLine = false,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
                enabled = !model.licenseBusy
            )
            Button(onClick = { model.activateLicense(code); code = "" },
                enabled = !model.licenseBusy && code.isNotBlank()) {
                Text(if (model.licenseBusy) "正在验证…" else "验证并激活")
            }
            if (model.licenseMessage.isNotBlank())
                Text(model.licenseMessage, color = MaterialTheme.colorScheme.error)
            if (model.licenseChecked && model.licenseFailure == "UNAVAILABLE") {
                TextButton(onClick = model::refreshLicense, enabled = !model.licenseBusy) { Text("重新检查授权") }
            }
        }
    }
}
