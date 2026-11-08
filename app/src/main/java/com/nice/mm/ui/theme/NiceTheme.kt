package com.nice.mm.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LightColors = lightColorScheme(
    primary = Color(0xFF8B5000), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDDB6), onPrimaryContainer = Color(0xFF2D1600),
    secondary = Color(0xFF725A42), secondaryContainer = Color(0xFFFFDCC0)
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB866), onPrimary = Color(0xFF4A2800),
    primaryContainer = Color(0xFF693C00), onPrimaryContainer = Color(0xFFFFDDB6),
    secondary = Color(0xFFE1C1A3), secondaryContainer = Color(0xFF58432E)
)

@Composable
fun NiceTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (dark) DarkColors else LightColors
    MaterialTheme(colorScheme = colors, typography = Typography(), content = content)
}
