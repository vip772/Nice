package com.nice.mm

import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nice.mm.ui.NiceDialogButton
import com.nice.mm.core.feature.VoicePlaybackTakeoverSettings as Takeover
import com.nice.mm.runtime.config.ConfigStore
import com.nice.mm.runtime.config.RuntimeDiagnostics
import com.nice.mm.runtime.config.VoicePlaybackInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Composable
internal fun VoicePlaybackPanel(
    player: ForwardVoicePlayer, info: VoicePlaybackInfo, status: String, busy: Boolean,
    playbackActions: Boolean, savedPath: String,
    waveformPeaks: FloatArray?, waveformUnavailable: Boolean,
    onSave: () -> Unit, onForward: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val actual = info.actualMs.takeIf { it > 0 } ?: player.duration.takeIf { player.prepared } ?: 0
    val comparable = info.declaredMs > 0 && actual > 0
    val mismatch = comparable && abs(actual.toLong() - info.declaredMs) >= 1000L
    val context = LocalContext.current
    val time = remember(info.sentAt) {
        if (info.sentAt == 0L) "未知" else SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date(info.sentAt))
    }
    val size = remember(info.bytes, context) {
        if (info.bytes == 0L) "未知" else Formatter.formatShortFileSize(context, info.bytes)
    }
    val bitrate = if (actual > 0 && info.bytes > 0) (info.bytes * 8.0 / actual).roundToInt() else 0
    // Old hosts can still open this window after the Nice APK has been replaced.
    val legacyFailure = status == "语音预览准备失败"
    var olderHost by remember(context, legacyFailure) { mutableStateOf(false) }
    LaunchedEffect(context, legacyFailure) {
        if (legacyFailure) olderHost = withContext(Dispatchers.IO) {
            val app = context.applicationContext
            try {
                val snapshot = RuntimeDiagnostics(app).snapshot()
                voiceHostNeedsRestart(app, snapshot.getLong(RuntimeDiagnostics.HOST_STARTED_AT))
            } catch (_: java.io.IOException) { false }
        }
    }
    // The PAGE/host/MediaPlayer preparation steps use the same first-frame geometry.
    // Only an explicit action on a prepared audio source shows business progress.
    val actionBusy = busy && player.prepared
    val message = if (busy && !actionBusy) "" else status
    val notice = if (olderHost && legacyFailure) VOICE_HOST_RESTART_HINT else message.ifBlank { player.error }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PlaybackDurationStatus(if (comparable) mismatch else null)
            if (notice.isNotBlank()) Text(notice, style = MaterialTheme.typography.bodySmall,
                color = if (actionBusy) colors.onSurfaceVariant else colors.error)
            if (savedPath.isNotEmpty()) SelectionContainer {
                Text("已保存到：$savedPath", color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
            if (actionBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            PlaybackTransport(player, busy, waveformPeaks, waveformUnavailable)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                ForwardVoicePlayer.RATES.forEach { (rate, label) ->
                    FilterChip(selected = player.rate == rate, enabled = player.prepared && !busy,
                        onClick = { player.selectRate(rate) }, label = { Text(label, maxLines = 1, softWrap = false) })
                }
            }
            if (player.rateUnavailable) Text("此音频不支持所选倍速", color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall)
            val items = listOf(
                "真实时长" to if (actual > 0) seconds(actual) else "未知",
                "声明时长" to if (info.declaredMs > 0) seconds(info.declaredMs) else "未知",
                "格式" to info.format.ifBlank { "未知" },
                "采样率" to if (info.sampleRate > 0) "${info.sampleRate} Hz" else "未知",
                "平均码率" to if (bitrate > 0) "≈$bitrate kbps" else "未知",
                "文件大小" to size,
                "发送者" to info.sender.ifBlank { "未知" },
                "发送时间" to time,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items.chunked(2).forEach { cells ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        cells.forEach { (label, value) ->
                            Surface(Modifier.weight(1f), shape = MaterialTheme.shapes.small,
                                color = colors.surfaceContainerHigh, border = BorderStroke(1.dp, colors.outlineVariant)) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(label, Modifier.weight(1f), color = colors.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelMedium, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis)
                                    Text(value, Modifier.weight(1.35f), textAlign = TextAlign.End,
                                        style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
        PlaybackTakeoverSwitch(Modifier.fillMaxWidth())
        if (playbackActions) {
            val enabled = player.prepared && !busy
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NiceDialogButton(secondary = true, onClick = onSave, enabled = enabled, modifier = Modifier.weight(1f)) { Text("保存") }
                NiceDialogButton(onClick = onForward, enabled = enabled, modifier = Modifier.weight(1f)) { Text("转发") }
            }
        }
    }
}

@Composable
private fun PlaybackDurationStatus(mismatch: Boolean?) {
    val colors = MaterialTheme.colorScheme
    val background = when (mismatch) {
        true -> colors.errorContainer
        false -> colors.surfaceContainerHigh
        null -> Color.Transparent
    }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small, color = background,
        contentColor = if (mismatch == true) colors.onErrorContainer else colors.onSurface) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically) {
            // Keep this slot measured before duration metadata arrives without showing a loading badge.
            Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                when (mismatch) {
                    true -> Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.fillMaxSize(),
                        tint = if (background.luminance() < .4f) Color(0xFFFFB4AB) else Color(0xFFB3261E))
                    false -> Box(Modifier.size(18.dp).background(Color(0xFF23723B), RoundedCornerShape(2.dp)),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                    null -> Unit
                }
            }
            Text(when (mismatch) {
                true -> "时长不一致"
                false -> "时长一致"
                null -> ""
            }, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium,
                minLines = 1, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PlaybackTransport(player: ForwardVoicePlayer, busy: Boolean, waveform: FloatArray?, unavailable: Boolean) {
    val duration = player.duration
    var drag by remember(duration) { mutableFloatStateOf(-1f) }
    val fraction = if (drag >= 0f) drag else if (duration > 0) player.position.toFloat() / duration else 0f
    val shown = if (drag >= 0f) (drag * duration).roundToInt() else player.position
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = MaterialTheme.shapes.small,
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(onClick = player::toggle, enabled = player.prepared && !busy, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = if (player.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (player.playing) "暂停" else "播放",
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (player.playing) {
                    if (waveform != null && duration > 0) VoicePlaybackBeat(waveform, player, duration, drag)
                    else if (unavailable) Text("波形不可用", color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(clock(shown), Modifier.widthIn(min = 32.dp), style = MaterialTheme.typography.labelSmall,
                        maxLines = 1, softWrap = false)
                    SeekTrack(
                        modifier = Modifier.weight(1f),
                        progress = fraction,
                        enabled = player.prepared && duration > 0 && !busy,
                        onValueChange = { drag = it },
                        onValueChangeFinished = {
                            if (drag >= 0f && duration > 0) player.seekTo((drag * duration).roundToInt())
                            drag = -1f
                        },
                    )
                    Text(knownTime(duration), Modifier.widthIn(min = 32.dp), style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.End, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

// Fixed relative heights, not fabricated frequency bands. Only the real voice level animates them.
private val voiceBeatProfile = floatArrayOf(
    .30f, .48f, .39f, .62f, .52f, .76f, .63f, .87f, .74f, 1f,
    .79f, .91f, .67f, .78f, .54f, .65f, .41f, .52f, .33f,
)

/** Interpolate between PCM envelope bin centers to avoid stepping at the sample boundaries. */
internal fun voiceBeatLevel(envelope: FloatArray, progress: Float): Float {
    val cursor = (progress * envelope.size - .5f).coerceIn(0f, envelope.lastIndex.toFloat())
    val left = cursor.toInt()
    val right = minOf(left + 1, envelope.lastIndex)
    return sqrt(envelope[left] + (envelope[right] - envelope[left]) * (cursor - left))
}

@Composable
private fun VoicePlaybackBeat(envelope: FloatArray, player: ForwardVoicePlayer, duration: Int, drag: Float) {
    val frameTime = remember { mutableLongStateOf(0L) }
    val followsPlayback = drag < 0f
    LaunchedEffect(followsPlayback) {
        // Leaving the playing-only branch removes this effect and the entire Canvas.
        if (followsPlayback) while (true) {
            withFrameNanos { frameTime.longValue = SystemClock.uptimeMillis() }
        }
    }
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(16.dp)) {
        val progress = if (followsPlayback) player.waveformPosition(frameTime.longValue) / duration else drag
        val level = voiceBeatLevel(envelope, progress)
        if (level == 0f) return@Canvas
        val step = size.width / voiceBeatProfile.size
        val stroke = minOf(step * .55f, 2.dp.toPx())
        val center = size.height / 2f
        val height = (center - stroke / 2f) * level
        for (index in voiceBeatProfile.indices) {
            val x = (index + .5f) * step
            val half = height * voiceBeatProfile[index]
            drawLine(color, Offset(x, center - half), Offset(x, center + half), strokeWidth = stroke, cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun SeekTrack(
    modifier: Modifier,
    progress: Float,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    val fraction = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier.height(28.dp)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                if (enabled) setProgress { value ->
                    currentOnValueChange(value.coerceIn(0f, 1f))
                    currentOnValueChangeFinished()
                    true
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val width = size.width.toFloat()
                    if (width <= 0f) return@awaitEachGesture
                    currentOnValueChange((down.position.x / width).coerceIn(0f, 1f))
                    down.consume()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            currentOnValueChange((change.position.x / width).coerceIn(0f, 1f))
                            change.consume()
                        }
                    } finally {
                        currentOnValueChangeFinished()
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val centerY = size.height / 2f
            val stroke = 3.dp.toPx()
            drawLine(colors.outlineVariant, Offset(0f, centerY), Offset(size.width, centerY), stroke, StrokeCap.Round)
            if (fraction > 0f) drawLine(colors.primary, Offset(0f, centerY), Offset(size.width * fraction, centerY),
                stroke, StrokeCap.Round)
        }
    }
}


@Composable
private fun PlaybackTakeoverSwitch(modifier: Modifier) {
    val context = LocalContext.current.applicationContext
    var value by remember(context) { mutableStateOf<Boolean?>(null) }
    var saving by remember(context) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var failure by remember(context) { mutableStateOf("") }
    LaunchedEffect(context) {
        try {
            value = withContext(Dispatchers.IO) { ConfigStore(context).read()[Takeover.ENABLED.id()] == true }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) { failure = "无法读取开关状态" }
    }
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Takeover.TITLE, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = value == true, enabled = value != null && !saving, onCheckedChange = { wanted ->
                    if (!saving) {
                        saving = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { ConfigStore(context).update(Takeover.ENABLED.id(), wanted) }
                                value = wanted
                                failure = ""
                            } catch (cancel: CancellationException) { throw cancel }
                            catch (_: Exception) { failure = "开关未保存，请重试" }
                            finally { saving = false }
                        }
                    }
                })
            }
            if (failure.isNotEmpty()) Text(failure, Modifier.padding(bottom = 8.dp),
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

internal const val VOICE_HOST_RESTART_HINT = "微信尚未加载新版 Nice。请完整退出并重新打开微信。"

/** Use the stored host-session timestamp, not the feature toggle or old log lines. Run off the UI thread. */
internal fun voiceHostNeedsRestart(context: Context, hostStartedAt: Long): Boolean {
    if (hostStartedAt <= 0L) return false
    return try {
        hostStartedAt < context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
    } catch (_: PackageManager.NameNotFoundException) { false }
      catch (_: SecurityException) { false }
}

private fun knownTime(millis: Int) = if (millis > 0) clock(millis) else "—"
private fun seconds(millis: Int) = String.format(Locale.getDefault(), "%.1f 秒", millis / 1000.0)
private fun clock(millis: Int): String {
    val seconds = millis / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}