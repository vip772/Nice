package com.nice.mm.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.nice.mm.SettingsModel
import com.nice.mm.runtime.license.OfflineLicenseClient

private val LicenseColors = lightColorScheme(
    primary = Color(0xFF5040B4), surface = Color.White, onSurface = Color(0xFF1C1D36),
    onSurfaceVariant = Color(0xFF51536A), surfaceContainerLow = Color(0xFFF5F5FC)
)
private val ActivateGradient = Brush.horizontalGradient(listOf(Color(0xFF6756E5), Color(0xFF4D3BC3)))

@Composable
internal fun LicenseRequiredPage(model: SettingsModel, modifier: Modifier) {
    LicenseSystemBars()
    val expired = model.licenseFailure == "EXPIRED"
    val unavailable = model.licenseChecked && model.licenseFailure == "UNAVAILABLE"
    val title = when {
        !model.licenseChecked -> "正在检查授权…"
        expired -> "授权已到期"
        else -> "等待授权"
    }
    val subtitle = when {
        !model.licenseChecked -> "正在读取本机信息，请稍候。"
        expired -> "请输入新的授权码，恢复 Nice 功能。"
        unavailable && model.licenseMessage.isBlank() -> "暂时无法验证授权，请重新检查。"
        else -> "请确认设备信息，复制机器码向作者申请授权。"
    }
    MaterialTheme(colorScheme = LicenseColors) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(LicenseNavy, LicensePaper)))) {
            Column(
                modifier.fillMaxSize().background(LicensePaper).imePadding().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LicenseHeader(title, subtitle, model.licenseDeviceId)
                Surface(
                    modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 18.dp),
                    shape = RoundedCornerShape(24.dp), shadowElevation = 2.dp
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        DeviceInformation(model)
                        HorizontalDivider(color = Color(0xFFE8E8F2))
                        ActivationForm(model)
                        if (unavailable) {
                            TextButton(onClick = model::refreshLicense, enabled = !model.licenseBusy) {
                                Text("重新检查授权")
                            }
                        }
                    }
                }
                Text("作者：$NICE_AUTHOR", Modifier.padding(vertical = 20.dp), color = LicenseColors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun LicenseSystemBars() {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    DisposableEffect(window, view) {
        val bars = WindowCompat.getInsetsController(window, view)
        val status = bars.isAppearanceLightStatusBars
        val navigation = bars.isAppearanceLightNavigationBars
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = true
        onDispose {
            bars.isAppearanceLightStatusBars = status
            bars.isAppearanceLightNavigationBars = navigation
        }
    }
}

@Composable
private fun DeviceInformation(model: SettingsModel) {
    val brand = Build.BRAND
    val phone = if (Build.MODEL.startsWith(brand, ignoreCase = true)) Build.MODEL else "$brand ${Build.MODEL}"
    val version = model.licenseHostVersion.ifBlank {
        if (model.diagnosticsUnavailable) "" else model.diagnostics.getString("hostVersion").orEmpty()
    }
    Text("设备信息", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DeviceRow("手机型号", phone)
        DeviceRow("安卓版本", "Android ${Build.VERSION.RELEASE}")
        DeviceRow("宿主版本", if (version.isBlank()) "暂未读取" else "微信 $version")
    }
    val deviceId = model.licenseDeviceId
    if (deviceId.isNotBlank()) {
        val context = LocalContext.current
        Surface(color = LicenseColors.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("本机机器码", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { copyDeviceId(context, deviceId) }) {
                        Icon(Icons.Outlined.ContentCopy, null, Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("复制")
                    }
                }
                SelectionContainer {
                    Text(deviceId, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun DeviceRow(label: String, value: String) {
    Row {
        Text("$label：", color = LicenseColors.onSurfaceVariant)
        Text(value, Modifier.weight(1f), fontWeight = FontWeight.Medium)
    }
}


@Composable
private fun ActivationForm(model: SettingsModel) {
    // Keep the entered license in memory only, never in a saved activity state.
    var code by remember { mutableStateOf("") }
    val context = LocalContext.current
    val busy = model.licenseBusy
    fun update(value: String) {
        if (value.length <= OfflineLicenseClient.MAX_CODE_CHARS) code = value
        else Toast.makeText(context, "授权码过长，请检查复制内容。", Toast.LENGTH_SHORT).show()
    }

    Text("输入授权码", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Surface(shape = MaterialTheme.shapes.large, color = LicenseColors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(start = 14.dp, top = 14.dp, end = 10.dp)) {
            BasicTextField(
                value = code, onValueChange = ::update, enabled = !busy,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "授权码" },
                minLines = 2, maxLines = 4,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = LicenseColors.onSurface),
                cursorBrush = SolidColor(LicenseColors.primary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                decorationBox = { field ->
                    Box {
                        if (code.isEmpty()) Text("请输入作者提供的授权码", color = LicenseColors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium)
                        field()
                    }
                }
            )
            TextButton(
                onClick = { pasteLicense(context)?.let(::update) },
                enabled = !busy, modifier = Modifier.align(Alignment.End)
            ) {
                Icon(Icons.Outlined.ContentPaste, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("粘贴")
            }
        }
    }
    if (model.licenseMessage.isNotBlank()) {
        Text(model.licenseMessage, color = LicenseColors.error, style = MaterialTheme.typography.bodyMedium)
    }
    val shape = MaterialTheme.shapes.large
    Button(
        onClick = { model.activateLicense(code) },
        enabled = !busy && code.isNotBlank(), shape = shape,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).background(ActivateGradient, shape),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent, contentColor = Color.White,
            disabledContainerColor = Color.White.copy(alpha = .22f), disabledContentColor = Color.White
        )
    ) {
        Text(if (busy) "正在验证…" else "立即激活", style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold)
    }
}

private fun copyDeviceId(context: Context, deviceId: String) {
    val clip = ClipData.newPlainText("Nice 机器码", deviceId)
    if (Build.VERSION.SDK_INT >= 33) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    val message = try {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        if (clipboard == null) {
            "剪贴板不可用"
        } else {
            clipboard.setPrimaryClip(clip)
            // Android 13+ already shows a system confirmation.
            if (Build.VERSION.SDK_INT >= 33) return
            "已复制完整机器码"
        }
    } catch (_: SecurityException) {
        "无法复制，请长按机器码手动复制。"
    }
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

private fun pasteLicense(context: Context): String? {
    // Only read explicit text on tap. Do not resolve Clipboard URIs or open streams.
    val text = try {
        context.getSystemService(ClipboardManager::class.java)?.primaryClip
            ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.trim()
    } catch (_: SecurityException) { null }
    if (!text.isNullOrBlank()) return text
    Toast.makeText(context, "剪贴板中没有可粘贴的文本。", Toast.LENGTH_SHORT).show()
    return null
}
