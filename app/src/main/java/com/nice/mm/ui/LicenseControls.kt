package com.nice.mm.ui

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel

private val DeviceTint = Brush.linearGradient(listOf(Color(0xFFF2F6FF), Color(0xFFEFECFF)))
private val ActionTint = Brush.verticalGradient(listOf(Color(0xFFF7F6FF), Color(0xFFE7E3FF)))
private val ActivateTint = Brush.linearGradient(listOf(Color(0xFF6556E5), Color(0xFF4934BB)))
private val ActionRim = Brush.verticalGradient(listOf(Color.White, Color(0xFFDAD5FA)))
private val ActivateRim = Brush.verticalGradient(listOf(Color(0x80FFFFFF), Color.Transparent))

@Composable
internal fun LicenseHeading(title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.size(4.dp, 18.dp).background(ActivateTint, CircleShape))
        Text(
            title, Modifier.padding(start = 9.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
        )
    }
}

@Composable
internal fun LicenseDevicePanel(model: SettingsModel) {
    val brand = Build.BRAND
    val phone = if (Build.MODEL.startsWith(brand, ignoreCase = true)) Build.MODEL else "$brand ${Build.MODEL}"
    val version = model.licenseHostVersion.ifBlank {
        if (model.diagnosticsUnavailable) "" else model.diagnostics.getString("hostVersion").orEmpty()
    }
    LicenseHeading("设备信息")
    Surface(
        shape = RoundedCornerShape(22.dp), shadowElevation = 2.dp,
        border = BorderStroke(1.dp, Color(0xFFE2E4FA))
    ) {
        Column(
            Modifier.fillMaxWidth().background(DeviceTint).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            DeviceRow(Icons.Outlined.PhoneAndroid, "手机型号", phone)
            DeviceRow(Icons.Outlined.Android, "安卓版本", "Android ${Build.VERSION.RELEASE}")
            DeviceRow(Icons.Outlined.ChatBubbleOutline, "宿主版本", if (version.isBlank()) "暂未读取" else "微信 $version")
        }
    }
}

@Composable
private fun DeviceRow(icon: ImageVector, label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Surface(Modifier.weight(1f), shape = RoundedCornerShape(16.dp), color = Color.White, shadowElevation = 1.dp) {
            Text(
                value, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
internal fun LicenseButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    primary: Boolean = false
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val depth by animateFloatAsState(if (pressed) 1f else 0f, tween(100), label = "License press")
    val ink = MaterialTheme.colorScheme.primary
    val elevation = if (primary) 6.dp else 2.dp
    Button(
        onClick = onClick, enabled = enabled, interactionSource = interactions, shape = CircleShape,
        modifier = modifier.graphicsLayer {
            shape = CircleShape
            translationY = 1.5.dp.toPx() * depth
            shadowElevation = if (enabled) elevation.toPx() * (1f - depth) else 0f
            ambientShadowColor = ink
            spotShadowColor = ink
        }.background(if (primary) ActivateTint else ActionTint, CircleShape),
        border = BorderStroke(1.dp, if (primary) ActivateRim else ActionRim),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent, contentColor = if (primary) Color.White else ink,
            disabledContainerColor = Color.White.copy(alpha = .25f),
            disabledContentColor = if (primary) Color.White else ink.copy(alpha = .55f)
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(
            text, style = if (primary) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center
        )
    }
}
