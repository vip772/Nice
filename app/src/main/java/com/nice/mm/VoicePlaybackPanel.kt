package com.nice.mm

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nice.mm.core.feature.VoicePlaybackTakeoverSettings as Takeover
import com.nice.mm.runtime.config.ConfigStore
import com.nice.mm.runtime.config.VoicePlaybackInfo
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VoicePlaybackPanel(
    player: ForwardVoicePlayer, info: VoicePlaybackInfo, status: String, busy: Boolean,
    onRetry: () -> Unit, onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val actual = info.actualMs.takeIf { it > 0 } ?: player.duration.takeIf { player.prepared } ?: 0
    val mismatch = info.declaredMs > 0 && actual > 0 && abs(actual.toLong() - info.declaredMs) >= 1000L
    val context = LocalContext.current
    val time = remember(info.sentAt) {
        if (info.sentAt == 0L) "未知" else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(info.sentAt))
    }
    val size = remember(info.bytes, context) {
        if (info.bytes == 0L) "未知" else Formatter.formatShortFileSize(context, info.bytes)
    }
    val bitrate = if (actual > 0 && info.bytes > 0) (info.bytes * 8.0 / actual).roundToInt() else 0
    val failure = status.ifBlank { player.error }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("语音消息播放器", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = onClose) { Text("关闭") }
        }
        HorizontalDivider(color = colors.outlineVariant)
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (mismatch) Surface(shape = RoundedCornerShape(16.dp), color = colors.errorContainer,
                contentColor = colors.onErrorContainer) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text("时长不一致", style = MaterialTheme.typography.titleMedium)
                    Text("声明 ${seconds(info.declaredMs)} · 真实 ${seconds(actual)}",
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (failure.isNotBlank()) Text(failure, style = MaterialTheme.typography.bodyMedium,
                color = if (busy) colors.onSurfaceVariant else colors.error)
            if (busy || player.loaded && !player.prepared) LinearProgressIndicator(Modifier.fillMaxWidth())
            PlaybackTransport(player, busy)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ForwardVoicePlayer.RATES.forEach { (rate, label) ->
                    FilterChip(selected = player.rate == rate, enabled = player.prepared && !busy,
                        onClick = { player.selectRate(rate) }, label = { Text(label) })
                }
            }
            if (player.rateUnavailable) Text("此音频不支持所选倍速", color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall)
            if (!busy && !player.prepared && failure.isNotBlank()) TextButton(onClick = onRetry) { Text("重试") }
            Surface(shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerHigh) {
                val items = listOf(
                    "真实时长" to if (actual > 0) seconds(actual) else "未知",
                    "声明时长" to if (info.declaredMs > 0) seconds(info.declaredMs) else "未知",
                    "格式" to info.format.ifBlank { "未知" },
                    "采样率" to if (info.sampleRate > 0) "${info.sampleRate} Hz" else "未知",
                    "平均码率（估算）" to if (bitrate > 0) "$bitrate kbps" else "未知",
                    "文件大小" to size,
                    "发送者" to info.sender.ifBlank { "未知" },
                    "发送时间" to time,
                )
                BoxWithConstraints(Modifier.fillMaxWidth().padding(12.dp)) {
                    val columns = if (maxWidth >= 260.dp && LocalDensity.current.fontScale <= 1.25f) 2 else 1
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items.chunked(columns).forEach { cells ->
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                cells.forEach { (label, value) ->
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                                        Text(value, style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                                            overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            PlaybackTakeoverSwitch()
        }
    }
}

@Composable
private fun PlaybackTransport(player: ForwardVoicePlayer, busy: Boolean) {
    val duration = player.duration
    var drag by remember(duration) { mutableFloatStateOf(-1f) }
    val shown = if (drag >= 0) (drag * duration).roundToInt() else player.position
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilledTonalButton(onClick = player::toggle, enabled = player.prepared && !busy,
            contentPadding = PaddingValues(horizontal = 10.dp)) { Text(if (player.playing) "暂停" else "播放") }
        Text(clock(shown), style = MaterialTheme.typography.labelMedium)
        Slider(value = if (duration > 0) (shown.toFloat() / duration).coerceIn(0f, 1f) else 0f,
            onValueChange = { drag = it }, onValueChangeFinished = {
                if (drag >= 0) player.seekTo((drag * duration).roundToInt())
                drag = -1f
            }, enabled = player.prepared && duration > 0 && !busy, modifier = Modifier.weight(1f))
        Text(knownTime(duration), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun PlaybackTakeoverSwitch() {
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
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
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

private fun knownTime(millis: Int) = if (millis > 0) clock(millis) else "—"
private fun seconds(millis: Int) = String.format(Locale.getDefault(), "%.1f 秒", millis / 1000.0)
private fun clock(millis: Int): String {
    val seconds = millis / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}