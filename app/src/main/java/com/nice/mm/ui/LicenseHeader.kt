package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal val LicenseNavy = Color(0xFF20234F)
internal val LicensePaper = Color(0xFFF6F7FC)

@Composable
internal fun LicenseHeader(title: String, subtitle: String, deviceId: String) {
    var helpOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().licenseBackdrop(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Nice 授权", Modifier.weight(1f), color = Color.White,
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                TextButton(onClick = { helpOpen = true }, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                    Icon(Icons.AutoMirrored.Outlined.HelpOutline, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("帮助")
                }
            }
            Column(Modifier.padding(start = 16.dp, top = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(title, color = Color.White, style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold)
                if (deviceId.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.PhoneAndroid, null, Modifier.size(16.dp), tint = Color.White)
                        Spacer(Modifier.width(6.dp))
                        Text("机器码尾号：${deviceId.takeLast(6)}", color = Color.White,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text(subtitle, color = Color.White, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    if (helpOpen) {
        AlertDialog(
            onDismissRequest = { helpOpen = false },
            title = { Text("如何激活 Nice？") },
            text = {
                Text("1. 核对设备信息，复制完整的本机机器码。\n\n" +
                    "2. 将机器码发给作者 $NICE_AUTHOR，获取本机授权码。\n\n" +
                    "3. 粘贴授权码，点击「立即激活」。激活后可在设置中查看有效期。")
            },
            confirmButton = { TextButton(onClick = { helpOpen = false }) { Text("知道了") } }
        )
    }
}

// Follow the measured header so large text moves the fade down with the card.
private fun Modifier.licenseBackdrop() = drawWithCache {
    val w = size.width
    val h = size.height
    val fade = 176.dp.toPx()
    val base = Brush.verticalGradient(listOf(LicenseNavy, Color(0xFF433C9B)), endY = h)
    val violet = Brush.radialGradient(listOf(Color(0xCC8253EE), Color.Transparent),
        center = Offset(w, h * .72f), radius = w * .82f)
    val bottom = Brush.verticalGradient(listOf(Color.Transparent, LicensePaper), startY = h, endY = h + fade)
    val glow = Brush.horizontalGradient(listOf(Color.Transparent, Color(0x805AE2FF), Color(0xAAFFB2FB)),
        startX = w * .5f, endX = w)
    val trails = List(5) { i ->
        Path().apply {
            moveTo(w * .48f, h * .65f)
            cubicTo(w * .78f, h * .62f, w * .78f, h * (.52f - .045f * i), w, h * (.5f - .09f * i))
        }
    }
    val area = Size(w, h + fade)
    val halo = Stroke(width = 12.dp.toPx())
    val line = Stroke(width = 1.dp.toPx())
    onDrawBehind {
        drawRect(base, size = area)
        drawRect(violet, size = area)
        trails.forEachIndexed { i, path ->
            drawPath(path, glow, alpha = .12f, style = halo)
            drawPath(path, glow, alpha = if (i == 2) 1f else .4f, style = line)
        }
        drawRect(bottom, size = area)
    }
}
