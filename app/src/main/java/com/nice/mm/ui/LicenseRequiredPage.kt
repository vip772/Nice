package com.nice.mm.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.nice.mm.SettingsModel
import com.nice.mm.runtime.license.OfflineLicenseClient
import kotlinx.coroutines.delay

private val LicenseColors = lightColorScheme(
    primary = Color(0xFF5040B4), surface = Color.White, onSurface = Color(0xFF1C1D36),
    onSurfaceVariant = Color(0xFF51536A)
)
private val BarGradient = Brush.verticalGradient(listOf(LicenseNavy, LicensePaper))
private val CardGradient = Brush.verticalGradient(listOf(Color.White, Color(0xFFFCFBFF)))
private val FieldGradient = Brush.verticalGradient(
    0f to Color(0xFFE8E8F5), .14f to Color(0xFFF4F4FC), 1f to Color(0xFFF8F8FF)
)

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
    val context = LocalContext.current
    val deviceId = model.licenseDeviceId
    var copySequence by remember { mutableIntStateOf(0) }
    MaterialTheme(colorScheme = LicenseColors) {
        Box(Modifier.fillMaxSize().background(BarGradient).then(modifier).background(LicensePaper).imePadding()) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LicenseHeader(title, subtitle)
                Surface(
                    modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 18.dp),
                    shape = RoundedCornerShape(28.dp), shadowElevation = 8.dp,
                    border = BorderStroke(1.dp, Color.White)
                ) {
                    Column(
                        Modifier.background(CardGradient).padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        LicenseDevicePanel(model)
                        LicenseButton(
                            text = "复制本机机器码", icon = Icons.Outlined.ContentCopy,
                            enabled = deviceId.isNotBlank(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            onClick = {
                                if (copyDeviceId(context, deviceId)) {
                                    copySequence++
                                } else {
                                    copySequence = 0
                                    Toast.makeText(context, "复制失败，请稍后重试。", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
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
            // Keep the notice outside the scroll layout and above the system clipboard preview.
            CopyNotice(copySequence, Modifier.align(Alignment.TopCenter)) { copySequence = 0 }
        }
    }
}

@Composable
private fun CopyNotice(sequence: Int, modifier: Modifier, onDismiss: () -> Unit) {
    if (sequence != 0) {
        val accessibility = LocalAccessibilityManager.current
        LaunchedEffect(sequence) {
            val timeout = accessibility?.calculateRecommendedTimeoutMillis(
                2_000L, containsIcons = true, containsText = true
            ) ?: 2_000L
            delay(timeout)
            onDismiss()
        }
    }
    AnimatedVisibility(
        visible = sequence != 0, enter = fadeIn(), exit = fadeOut(),
        modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Surface(
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            shape = RoundedCornerShape(24.dp), shadowElevation = 4.dp,
            color = Color(0xFFE0F8EA), contentColor = Color(0xFF12623E)
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CheckCircle, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("复制成功，请发送至作者${NICE_AUTHOR}。", style = MaterialTheme.typography.labelLarge)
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
private fun ActivationForm(model: SettingsModel) {
    // Keep the entered license in memory only, never in a saved activity state.
    var code by remember { mutableStateOf("") }
    val context = LocalContext.current
    val busy = model.licenseBusy
    var focused by remember { mutableStateOf(false) }
    fun update(value: String) {
        when {
            value.length > OfflineLicenseClient.MAX_CODE_CHARS ->
                Toast.makeText(context, "授权码过长，请检查复制内容。", Toast.LENGTH_SHORT).show()
            model.licenseDeviceId.isNotBlank() && value.trim() == model.licenseDeviceId ->
                Toast.makeText(context, "这是本机机器码，请粘贴作者提供的授权码。", Toast.LENGTH_SHORT).show()
            else -> code = value
        }
    }

    LicenseHeading("输入授权码")
    Surface(
        shape = RoundedCornerShape(18.dp),
        border = if (focused) BorderStroke(2.dp, LicenseColors.primary) else BorderStroke(1.dp, Color(0xFFDDDFF2))
    ) {
        Column(Modifier.fillMaxWidth().background(FieldGradient).padding(12.dp)) {
            BasicTextField(
                value = code, onValueChange = ::update, enabled = !busy,
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = "授权码" },
                // The issued license itself contains the complete device ID. Mask only its presentation.
                visualTransformation = remember { PasswordVisualTransformation() },
                minLines = 2, maxLines = 4,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = LicenseColors.onSurface),
                cursorBrush = SolidColor(LicenseColors.primary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                decorationBox = { field ->
                    Box {
                        if (code.isEmpty()) Text("请输入作者提供的授权码", color = LicenseColors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium)
                        field()
                    }
                }
            )
            LicenseButton(
                text = "粘贴", icon = Icons.Outlined.ContentPaste, enabled = !busy,
                modifier = Modifier.align(Alignment.End), onClick = { pasteLicense(context)?.let(::update) }
            )
        }
    }
    if (model.licenseMessage.isNotBlank()) {
        Text(model.licenseMessage, color = LicenseColors.error, style = MaterialTheme.typography.bodyMedium)
    }
    LicenseButton(
        text = if (busy) "正在验证…" else "立即激活", primary = true,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        enabled = !busy && code.isNotBlank(), onClick = { model.activateLicense(code) }
    )
}

private fun copyDeviceId(context: Context, deviceId: String): Boolean {
    val clip = ClipData.newPlainText("Nice 机器码", deviceId)
    if (Build.VERSION.SDK_INT >= 33) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    return try {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        clipboard.setPrimaryClip(clip)
        true
    } catch (_: SecurityException) {
        false
    }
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
