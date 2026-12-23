package com.nice.mm.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

/** Scaling the face, not the hit area, keeps the endpoints fixed while dragging. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NiceDialogSlider(
    value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val accent = if (enabled) colors.primary else colors.onSurface.copy(alpha = .38f)
    val groove = remember(colors) {
        Brush.verticalGradient(listOf(
            colors.onSurface.copy(alpha = .23f), colors.onSurface.copy(alpha = .10f), colors.surfaceBright,
        ))
    }
    val fill = remember(accent, colors) {
        Brush.horizontalGradient(listOf(accent, lerp(accent, colors.secondary, .32f)))
    }
    Slider(
        value = value, onValueChange = onValueChange, valueRange = valueRange,
        enabled = enabled, interactionSource = interactions,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
        thumb = {
            val dragged by interactions.collectIsDraggedAsState()
            val scale by animateFloatAsState(if (dragged) 1.14f else 1f, tween(100), label = "Nice dialog thumb")
            val face = remember(accent, colors) {
                Brush.verticalGradient(listOf(lerp(accent, colors.surface, .18f), accent, lerp(accent, colors.scrim, .12f)))
            }
            Box(Modifier.requiredSize(22.dp).graphicsLayer {
                shape = CircleShape
                scaleX = scale
                scaleY = scale
                shadowElevation = 3.dp.toPx()
            }.background(colors.surfaceContainerLowest, CircleShape)
                .border(1.dp, accent.copy(alpha = .32f), CircleShape).padding(3.dp)
                .background(face, CircleShape))
        },
        track = { state ->
            val span = valueRange.endInclusive - valueRange.start
            val fraction = if (span > 0f) ((state.value - valueRange.start) / span).coerceIn(0f, 1f) else 0f
            Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(groove)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(fill))
            }
        },
    )
}
