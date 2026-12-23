package com.nice.mm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** A surface, not a window: transparent activities and bottom panels keep their own hit area. */
@Composable
internal fun NiceDialogSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val rim = lerp(colors.outlineVariant, colors.primary, .32f)
    val cut = lerp(colors.surfaceBright, colors.onSurface, .08f)
    val inner = RoundedCornerShape(26.dp)
    val material = remember(colors) {
        Brush.linearGradient(listOf(
            lerp(colors.surfaceContainerLow, colors.primaryContainer, .24f),
            colors.surfaceContainerLow, colors.surfaceContainer,
        ))
    }
    Surface(modifier, shape = RoundedCornerShape(28.dp), shadowElevation = 12.dp,
        color = colors.surface, contentColor = colors.onSurface, border = BorderStroke(2.dp, rim)) {
        // Both strokes are solid. Only the recessed face receives a light gradient.
        Box(Modifier.padding(2.dp).background(material, inner).border(1.dp, cut, inner)
            .padding(1.dp).clip(RoundedCornerShape(25.dp)),
            propagateMinConstraints = true) { content() }
    }
}

/** Apply bodyModifier to the one finite content block between the title and actions. */
@Composable
internal fun NiceDialogFrame(
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.(bodyModifier: Modifier) -> Unit,
) {
    Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints {
            NiceDialogSurface(Modifier.sizeIn(maxWidth = minOf(460.dp, maxWidth * .92f), maxHeight = maxHeight * .95f)
                .fillMaxWidth()) {
                // Scroll the whole window when the title and actions could crowd out the editor.
                val compact = maxHeight * .95f < 290.dp * LocalDensity.current.fontScale
                val scroll = rememberScrollState()
                Column(if (compact) Modifier.verticalScroll(scroll) else Modifier) {
                    val body = if (compact) Modifier else Modifier.weight(1f, fill = false).verticalScroll(scroll)
                    content(body)
                }
            }
        }
    }
}

@Composable
private fun faceLight(): Brush {
    val shadow = MaterialTheme.colorScheme.scrim
    return remember(shadow) {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = .22f), Color.Transparent, shadow.copy(alpha = .10f)))
    }
}

@Composable
internal fun NiceDialogHeader(icon: ImageVector, danger: Boolean = false, title: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(14.dp), color = if (danger) colors.error else colors.primary,
            shadowElevation = 3.dp) {
            Icon(icon, null, Modifier.size(44.dp).background(faceLight()).padding(9.dp),
                tint = if (danger) colors.onError else colors.onPrimary)
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f).semantics { heading() }) {
            ProvideTextStyle(MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold), title)
        }
    }
}

@Composable
internal fun NiceDialogSection(highlight: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp), shadowElevation = if (highlight) 3.dp else 1.dp,
        color = if (highlight) lerp(colors.surface, colors.primaryContainer, .55f) else colors.surface,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, if (highlight) colors.primary.copy(alpha = .32f) else colors.outlineVariant.copy(alpha = .5f)),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), content = content)
    }
}

@Composable
internal fun NiceDialogButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    secondary: Boolean = false, danger: Boolean = false,
    colors: ButtonColors = when {
        secondary -> ButtonDefaults.filledTonalButtonColors(MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurface)
        danger -> ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError)
        else -> ButtonDefaults.buttonColors()
    },
    content: @Composable RowScope.() -> Unit,
) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier.width(IntrinsicSize.Max), colors = colors, shape = CircleShape,
        elevation = ButtonDefaults.buttonElevation(defaultElevation = if (secondary) 1.dp else 3.dp, pressedElevation = 1.dp),
        contentPadding = PaddingValues(0.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).then(if (enabled) Modifier.background(faceLight()) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

internal enum class DialogPurpose { Info, Edit, Choose, Color, Destructive }

/** For finite prompts and editors only. Lists keep their own bounded scrolling in NiceDialogSurface. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NiceAlertDialog(
    onDismissRequest: () -> Unit, confirmButton: @Composable () -> Unit,
    title: @Composable () -> Unit, text: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    purpose: DialogPurpose = DialogPurpose.Info,
) {
    NiceDialogFrame(onDismissRequest) { body ->
        NiceDialogHeader(when (purpose) {
            DialogPurpose.Info -> Icons.Outlined.Info
            DialogPurpose.Edit -> Icons.Outlined.Edit
            DialogPurpose.Choose -> Icons.Outlined.Checklist
            DialogPurpose.Color -> Icons.Outlined.Palette
            DialogPurpose.Destructive -> Icons.Outlined.WarningAmber
        }, danger = purpose == DialogPurpose.Destructive, title = title)
        Box(body.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
            NiceDialogSection {
                Box(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                    ProvideTextStyle(MaterialTheme.typography.bodyMedium, text)
                }
            }
        }
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            dismissButton?.invoke()
            confirmButton()
        }
    }
}

/** Anchored choices remain menus: keep focus, dismissal, positioning and selection semantics. */
@Composable
internal fun NiceDropdownMenu(
    expanded: Boolean, onDismissRequest: () -> Unit, offset: DpOffset = DpOffset.Zero,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    DropdownMenu(expanded = expanded, onDismissRequest = onDismissRequest, offset = offset,
        shape = RoundedCornerShape(18.dp), containerColor = colors.surfaceContainerLow,
        shadowElevation = 8.dp, border = BorderStroke(1.dp, lerp(colors.outlineVariant, colors.primary, .32f)),
        content = content)
}
