package com.nice.mm.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import com.nice.mm.core.feature.MonetPalette.Role
import com.nice.mm.runtime.host.monet.MonetUiTheme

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
fun NiceTheme(snapshot: MonetUiTheme.Snapshot? = null, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val base = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (dark) DarkColors else LightColors
    val colors = remember(snapshot, dark, base) {
        snapshot?.colorsFor(dark)?.let { base.withMonet(it) } ?: base
    }
    MaterialTheme(colorScheme = colors, typography = Typography(), content = content)
}

private fun ColorScheme.withMonet(theme: MonetUiTheme.Colors): ColorScheme {
    fun role(role: Role, original: Color) = Color(theme.color(role, original.toArgb()))
    fun label(role: Role, original: Color, fill: Color, originalFill: Color) = Color(
        MonetUiTheme.readable(theme.color(role, original.toArgb()), original.toArgb(), fill.toArgb(), originalFill.toArgb())
    )

    val page = role(Role.BACKGROUND, background)
    val card = role(Role.SURFACE, surface)
    val variant = role(Role.SURFACE_VARIANT, surfaceVariant)
    val action = if (theme.accents()) label(Role.PRIMARY, primary, card, surface) else primary
    val primaryFill = role(Role.PRIMARY_CONTAINER, primaryContainer)
    val secondaryFill = role(Role.SECONDARY_CONTAINER, secondaryContainer)
    val secondaryAction = if (theme.accents()) label(Role.SECONDARY, secondary, card, surface) else secondary
    val low = if (theme.isDark) variant else card
    val high = if (theme.isDark) card else variant
    val tinted = if (theme.surfaces()) card else surfaceContainer
    val tertiaryAction = if (theme.accents()) label(Role.SECONDARY, tertiary, card, surface) else tertiary
    val thirdFill = role(Role.SECONDARY_CONTAINER, tertiaryContainer)
    return copy(
        primary = action, onPrimary = label(Role.ON_PRIMARY, onPrimary, action, primary),
        primaryContainer = primaryFill,
        onPrimaryContainer = label(Role.ON_PRIMARY_CONTAINER, onPrimaryContainer, primaryFill, primaryContainer),
        inversePrimary = label(Role.PRIMARY, inversePrimary, inverseSurface, inverseSurface),
        secondary = secondaryAction, onSecondary = label(Role.ON_SECONDARY, onSecondary, secondaryAction, secondary),
        secondaryContainer = secondaryFill,
        onSecondaryContainer = label(Role.ON_SECONDARY_CONTAINER, onSecondaryContainer, secondaryFill, secondaryContainer),
        tertiary = tertiaryAction, onTertiary = label(Role.ON_SECONDARY, onTertiary, tertiaryAction, tertiary),
        tertiaryContainer = thirdFill,
        onTertiaryContainer = label(Role.ON_SECONDARY_CONTAINER, onTertiaryContainer, thirdFill, tertiaryContainer),
        background = page, onBackground = label(Role.ON_SURFACE, onBackground, page, background),
        surface = card, onSurface = label(Role.ON_SURFACE, onSurface, card, surface),
        surfaceVariant = variant,
        onSurfaceVariant = label(Role.ON_SURFACE_VARIANT, onSurfaceVariant, variant, surfaceVariant),
        surfaceTint = role(Role.PRIMARY, surfaceTint), outline = role(Role.OUTLINE, outline),
        outlineVariant = role(Role.DIVIDER, outlineVariant),
        surfaceBright = if (theme.surfaces()) high else surfaceBright,
        surfaceDim = if (theme.surfaces()) low else surfaceDim,
        surfaceContainer = tinted,
        surfaceContainerLow = if (theme.surfaces()) card else surfaceContainerLow,
        surfaceContainerLowest = if (theme.surfaces()) page else surfaceContainerLowest,
        surfaceContainerHigh = if (theme.surfaces()) variant else surfaceContainerHigh,
        surfaceContainerHighest = if (theme.surfaces()) variant else surfaceContainerHighest,
    )
}
