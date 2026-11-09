package com.nice.mm.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import java.util.Locale

@Composable
internal fun GradientEditor(model: SettingsModel, key: SettingKey<String>, title: String) {
    var open by remember { mutableStateOf(false) }
    val saved = model.value(key)
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            GradientPreview(saved.split(',').map { Color(android.graphics.Color.parseColor(it)) })
            TextButton(onClick = { open = true }, enabled = !model.busy) { Text("编辑颜色") }
        }
    }
    if (!open) return
    var stops by remember(saved) { mutableStateOf(saved.split(',')) }
    var selected by remember { mutableIntStateOf(0) }
    var hex by remember(selected, stops) { mutableStateOf(stops[selected]) }
    val parsed = runCatching { android.graphics.Color.parseColor(stops[selected]) }.getOrDefault(0xFFFF0000.toInt())
    val hsv = remember(parsed) { FloatArray(3).also { android.graphics.Color.colorToHSV(parsed, it) } }
    val currentStops by rememberUpdatedState(stops)
    val currentAlpha by rememberUpdatedState(android.graphics.Color.alpha(parsed))
    fun update(h: Float, s: Float, v: Float, alpha: Int = currentAlpha) {
        val value = android.graphics.Color.HSVToColor(alpha, floatArrayOf(h, s, v))
        stops = currentStops.toMutableList().also { it[selected] = String.format(Locale.ROOT, "#%08X", value) }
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
                val hue = hsv[0]
                Canvas(Modifier.fillMaxWidth().height(150.dp)
                    .pointerInput(hue, selected) {
                        detectTapGestures { p -> update(hue, (p.x / size.width).coerceIn(0f, 1f), 1f - (p.y / size.height).coerceIn(0f, 1f)) }
                    }.pointerInput(hue, selected) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            update(hue, (change.position.x / size.width).coerceIn(0f, 1f), 1f - (change.position.y / size.height).coerceIn(0f, 1f))
                        }
                    }) {
                    drawRect(Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f))))
                    drawRect(Brush.horizontalGradient(listOf(Color.White, Color.Transparent)))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                    drawCircle(Color.White, 6.dp.toPx(), Offset(hsv[1] * size.width, (1f - hsv[2]) * size.height), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                }
                Text("色相")
                Slider(value = hsv[0], onValueChange = { update(it, hsv[1], hsv[2]) }, valueRange = 0f..359.9f)
                Text("不透明度")
                Slider(value = android.graphics.Color.alpha(parsed) / 255f,
                    onValueChange = { update(hsv[0], hsv[1], hsv[2], (it * 255).toInt()) })
                val valid = hex.matches(Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?"))
                OutlinedTextField(value = hex, onValueChange = { hex = it.take(9) }, label = { Text("#RRGGBB / #AARRGGBB") }, singleLine = true, isError = !valid)
                TextButton(onClick = { stops = stops.toMutableList().also { it[selected] = hex } }, enabled = valid) { Text("应用颜色值") }
                TextButton(onClick = { selected = 0; stops = key.defaultValue().split(',') }) { Text("恢复默认") }
            }
        }, confirmButton = { TextButton(onClick = { model.update(key, stops.joinToString(",")); open = false }, enabled = !model.busy) { Text("保存") } },
        dismissButton = { TextButton(onClick = { open = false }) { Text("取消") } })
}

@Composable
private fun GradientPreview(colors: List<Color>) {
    Box(Modifier.fillMaxWidth().height(32.dp).background(Brush.horizontalGradient(colors), MaterialTheme.shapes.small))
}
