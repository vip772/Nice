package com.nice.mm

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Compact, window-owned playback controls; seeking keeps the standard Slider semantics. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ForwardVoiceControls(
    player: ForwardVoicePlayer,
    busy: Boolean,
    onPreview: () -> Unit,
    onSend: () -> Unit,
    previewOnly: Boolean = false,
    onClose: () -> Unit = {}
) {
    val enabled = player.prepared && !busy
    var dragged by remember(player, enabled) { mutableStateOf<Float?>(null) }
    val colors = SliderDefaults.colors()

    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (player.prepared) "试听" else if (player.loaded) "正在加载试听…" else "点击预览后可试听",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${voiceTime(dragged?.toInt() ?: player.position)} / ${voiceTime(player.duration)}",
                    style = MaterialTheme.typography.labelMedium
                )
            }
            Slider(
                value = dragged ?: player.position.toFloat(),
                onValueChange = { dragged = it },
                valueRange = 0f..player.duration.coerceAtLeast(1).toFloat(),
                enabled = enabled,
                onValueChangeFinished = {
                    dragged?.let { player.seekTo(it.toInt()) }
                    dragged = null
                },
                modifier = Modifier.fillMaxWidth(),
                colors = colors,
                thumb = { Spacer(Modifier.size(0.dp)) },
                track = { state ->
                    SliderDefaults.Track(
                        sliderState = state,
                        modifier = Modifier.height(4.dp),
                        enabled = enabled,
                        colors = colors,
                        drawStopIndicator = null,
                        thumbTrackGapSize = 0.dp
                    )
                }
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { player.seekTo(player.position - SEEK_STEP_MILLIS) }, enabled = enabled) {
                    Icon(VoiceControlIcons.Rewind, contentDescription = "后退5秒")
                }
                FilledTonalIconButton(onClick = player::toggle, enabled = enabled) {
                    Icon(
                        imageVector = if (player.playing) VoiceControlIcons.Pause else VoiceControlIcons.Play,
                        contentDescription = if (player.playing) "暂停" else "播放"
                    )
                }
                IconButton(onClick = { player.seekTo(player.position + SEEK_STEP_MILLIS) }, enabled = enabled) {
                    Icon(VoiceControlIcons.FastForward, contentDescription = "快进5秒")
                }
            }
        }
    }
    if (player.error.isNotEmpty()) {
        Text(player.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)
    ) {
        FilledTonalButton(onClick = onPreview, enabled = !busy, modifier = Modifier.widthIn(min = 96.dp)) {
            Text(if (player.loaded) "重载" else "预览")
        }
        Button(onClick = if (previewOnly) onClose else onSend, enabled = previewOnly || !busy, modifier = Modifier.widthIn(min = 96.dp)) {
            Text(if (previewOnly) "关闭" else "发送")
        }
    }
}

private const val SEEK_STEP_MILLIS = 5_000

private fun voiceTime(millis: Int): String {
    val seconds = millis.coerceAtLeast(0) / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

/** Fixed vector paths are built once, with no bitmap decoding or per-frame path allocation. */
private object VoiceControlIcons {
    val Rewind = ImageVector.Builder("VoiceRewind", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(11f, 5f); lineTo(2f, 12f); lineTo(11f, 19f); close()
            moveTo(22f, 5f); lineTo(13f, 12f); lineTo(22f, 19f); close()
        }
    }.build()
    val Play = ImageVector.Builder("VoicePlay", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(8f, 5f); lineTo(19f, 12f); lineTo(8f, 19f); close()
        }
    }.build()
    val Pause = ImageVector.Builder("VoicePause", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(6f, 5f); lineTo(10f, 5f); lineTo(10f, 19f); lineTo(6f, 19f); close()
            moveTo(14f, 5f); lineTo(18f, 5f); lineTo(18f, 19f); lineTo(14f, 19f); close()
        }
    }.build()
    val FastForward = ImageVector.Builder("VoiceFastForward", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(2f, 5f); lineTo(11f, 12f); lineTo(2f, 19f); close()
            moveTo(13f, 5f); lineTo(22f, 12f); lineTo(13f, 19f); close()
        }
    }.build()
}
