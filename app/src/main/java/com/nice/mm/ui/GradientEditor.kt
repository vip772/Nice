package com.nice.mm.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import java.util.Locale

@Composable
internal fun GradientEditor(model: SettingsModel, key: SettingKey<String>, title: String,
                            colorStops: Int = 3, compact: Boolean = false) {
    GradientEditor(
        value = model.value(key),
        defaultValue = key.defaultValue(),
        title = title,
        colorStops = colorStops,
        enabled = !model.busy,
        compact = compact,
    ) { model.update(key, it) }
}

@Composable
internal fun GradientEditor(
    value: String,
    defaultValue: String,
    title: String,
    colorStops: Int = 3,
    enabled: Boolean = true,
    collapseDuplicate: Boolean = false,
    onRestoreDefault: (() -> Unit)? = null,
    compact: Boolean = false,
    onSave: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    fun normalized(raw: String): List<String> {
        val valid = raw.split(',').mapNotNull { part ->
            runCatching { android.graphics.Color.parseColor(part); part }.getOrNull()
        }.take(colorStops)
        return (if (valid.isEmpty()) defaultValue.split(',') else valid).let { colors ->
            List(colorStops) { index -> colors.getOrElse(index) { colors.last() } }
        }
    }
    if (compact) {
        MonitorAction(title, enabled = enabled) { open = true }
    } else {
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                GradientPreview(normalized(value).map { Color(android.graphics.Color.parseColor(it)) })
                TextButton(onClick = { open = true }, enabled = enabled) { Text("编辑颜色") }
            }
        }
    }
    if (!open) return
    var stops by remember(value, defaultValue) { mutableStateOf(normalized(value)) }
    var selected by remember { mutableIntStateOf(0) }
    var hex by remember(selected, stops) { mutableStateOf(stops[selected]) }
    val validHex = hex.matches(Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?"))
    val parsed = runCatching { android.graphics.Color.parseColor(stops[selected]) }.getOrDefault(0xFFFF0000.toInt())
    val hsv = remember(parsed) { FloatArray(3).also { android.graphics.Color.colorToHSV(parsed, it) } }
    val currentStops by rememberUpdatedState(stops)
    val currentAlpha by rememberUpdatedState(android.graphics.Color.alpha(parsed))
    fun update(h: Float, s: Float, v: Float, alpha: Int = currentAlpha) {
        val color = android.graphics.Color.HSVToColor(alpha, floatArrayOf(h, s, v))
        stops = currentStops.toMutableList().also { it[selected] = String.format(Locale.ROOT, "#%08X", color) }
    }
    AlertDialog(onDismissRequest = { open = false }, title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GradientPreview(stops.map { Color(android.graphics.Color.parseColor(it)) })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    stops.indices.forEach { index ->
                        FilterChip(selected = selected == index, onClick = { selected = index },
                            label = { Text("颜色${index + 1}") })
                    }
                }
                SpectrumPalette(hsv[0], hsv[1], hsv[2]) { h, saturation, brightness ->
                    update(h, saturation, brightness)
                }
                Text("不透明度")
                Slider(value = android.graphics.Color.alpha(parsed) / 255f,
                    onValueChange = { update(hsv[0], hsv[1], hsv[2], (it * 255).toInt()) })
                OutlinedTextField(value = hex, onValueChange = { hex = it.take(9) }, label = { Text("#RRGGBB / #AARRGGBB") }, singleLine = true, isError = !validHex)
                TextButton(onClick = { stops = stops.toMutableList().also { it[selected] = hex } }, enabled = validHex) { Text("应用颜色值") }
                TextButton(onClick = {
                    val restore = onRestoreDefault
                    if (restore == null) {
                        selected = 0
                        stops = normalized(defaultValue)
                    } else {
                        restore()
                        open = false
                    }
                }, enabled = enabled) { Text("恢复默认") }
            }
        }, confirmButton = {
            TextButton(onClick = {
                val saved = stops.toMutableList().also { it[selected] = hex }
                val encoded = saved.joinToString(",")
                onSave(if (collapseDuplicate && saved.distinct().size == 1) saved.first() else encoded)
                open = false
            }, enabled = enabled && validHex) { Text("保存") }
        }, dismissButton = { TextButton(onClick = { open = false }) { Text("取消") } })
}

@Composable
private fun GradientPreview(colors: List<Color>) {
    Box(Modifier.fillMaxWidth().height(32.dp).background(Brush.horizontalGradient(if (colors.size == 1) colors + colors else colors), MaterialTheme.shapes.small))
}

/** All hues remain visible; gestures consume the palette drag, not the page scroll. */
@Composable
internal fun SpectrumPalette(hue: Float, saturation: Float, brightness: Float,
                            onColor: (Float, Float, Float) -> Unit) {
    val latest by rememberUpdatedState(onColor)
    val currentSaturation by rememberUpdatedState(saturation)
    val currentBrightness by rememberUpdatedState(brightness)
    val rainbow = remember {
        (0..6).map { Color(android.graphics.Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) }
    }
    Row(Modifier.fillMaxWidth().height(180.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Canvas(Modifier.weight(1f).fillMaxHeight().pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                fun select(p: Offset) {
                    val x = (p.x / size.width).coerceIn(0f, 1f)
                    val y = (p.y / size.height).coerceIn(0f, 1f)
                    latest(x * 359.9f, (y * 2f).coerceAtMost(1f), (2f - y * 2f).coerceAtMost(1f))
                }
                down.consume()
                select(down.position)
                do {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    change.consume()
                    if (change.pressed) select(change.position)
                } while (event.changes.any { it.id == down.id && it.pressed })
            }
        }) {
            drawRect(Brush.horizontalGradient(rainbow))
            drawRect(Brush.verticalGradient(0f to Color.White, 0.5f to Color.Transparent, 1f to Color.Black))
            val y = if (brightness >= 0.999f) saturation / 2f else 1f - brightness / 2f
            val point = Offset(hue / 360f * size.width, y * size.height)
            drawCircle(Color.Black, 7.dp.toPx(), point, style = Stroke(3.dp.toPx()))
            drawCircle(Color.White, 7.dp.toPx(), point, style = Stroke(1.5.dp.toPx()))
        }
        Canvas(Modifier.width(24.dp).fillMaxHeight().pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                fun select(p: Offset) {
                    latest((p.y / size.height).coerceIn(0f, 1f) * 359.9f, currentSaturation, currentBrightness)
                }
                down.consume()
                select(down.position)
                do {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    change.consume()
                    if (change.pressed) select(change.position)
                } while (event.changes.any { it.id == down.id && it.pressed })
            }
        }) {
            drawRect(Brush.verticalGradient(rainbow))
            val y = hue / 360f * size.height
            drawLine(Color.Black, Offset(0f, y), Offset(size.width, y), 4.dp.toPx())
            drawLine(Color.White, Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
        }
    }
}
