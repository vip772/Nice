package com.nice.mm

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nice.mm.core.feature.VoiceHiFi
import com.nice.mm.core.feature.VoicePanelSettings as S
import com.nice.mm.runtime.config.ConfigStore
import com.nice.mm.ui.PaymentChoiceRow
import com.nice.mm.ui.PaymentSwitchRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val presets = listOf("自然通透", "人声清晰", "音乐增强", "温暖醇厚", "纯净降噪", "自定义")
private val controls = listOf("智能降噪", "人声清晰", "低频增强", "高频通透", "动态均衡")

internal data class PanelTuning(val enabled: Boolean, val local: VoiceHiFi, val music: VoiceHiFi) {
    fun forSource(song: Boolean) = if (song) music else local
    fun sendValue(song: Boolean) = if (enabled) forSource(song).encode() else "off"
}

@Composable
internal fun HiFiChip(on: Boolean, available: Boolean, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val fill = if (on) colors.primary else colors.surfaceContainerHighest
    val ink = if (on) colors.onPrimary else colors.onSurfaceVariant
    Box(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        .semantics { contentDescription = if (on) "HiFi 音质，已开启" else "HiFi 音质，已关闭" }
        .clickable(enabled = available, role = Role.Button, onClick = open), contentAlignment = Alignment.Center) {
        Surface(shape = CircleShape, color = fill, shadowElevation = if (on) 2.dp else 0.dp) {
            Text("HiFi", Modifier.background(Brush.verticalGradient(listOf(
                ink.copy(alpha = if (on) .10f else .03f), ink.copy(alpha = 0f),
            ))).padding(horizontal = 11.dp, vertical = 6.dp), color = ink,
                style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
internal fun HiFiDialog(
    saved: PanelTuning, song: Boolean, names: List<String>, initial: Int, busy: Boolean,
    playing: Boolean, compare: (Int, VoiceHiFi) -> Unit, stop: () -> Unit,
    abort: () -> Unit, finish: (PanelTuning?) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var active by remember { mutableStateOf(saved.enabled) }
    var recipe by remember { mutableStateOf(saved.forSource(song)) }
    var custom by remember { mutableStateOf<VoiceHiFi?>(recipe.takeIf { it.preset() == VoiceHiFi.CUSTOM }) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var sample by remember { mutableIntStateOf(initial.takeIf { it in names.indices } ?: 0) }
    var comparing by remember { mutableStateOf(false) }
    val canEdit = !busy && !saving
    val audition = comparing && playing
    val latestFinish by rememberUpdatedState<(PanelTuning?) -> Unit> { next ->
        if (audition) stop()
        finish(next)
    }
    fun cancel() {
        if (busy) abort() else if (!saving) latestFinish(null)
    }
    fun manual(index: Int = -1, value: Int = 0, limiter: Boolean = recipe.limiter()) {
        val values = recipe.levels()
        if (index >= 0) values[index] = value
        recipe = VoiceHiFi(VoiceHiFi.CUSTOM, values[0], values[1], values[2], values[3], values[4], limiter)
        custom = recipe
    }
    fun save() {
        if (!canEdit) return
        saving = true
        val next = if (song) saved.copy(enabled = active, music = recipe) else saved.copy(enabled = active, local = recipe)
        val key = if (song) S.MUSIC_TONE else S.LOCAL_TONE
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    ConfigStore(context).updateAll(mapOf(S.HIFI.id() to next.enabled, key.id() to next.forSource(song).encode()))
                }
                latestFinish(next)
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { error = true }
            finally { saving = false }
        }
    }
    AlertDialog(
        onDismissRequest = { cancel() },
        title = { Text(if (song) "HiFi · 歌单" else "HiFi · 本地与收藏") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                PaymentSwitchRow("发送前增强", active, canEdit) {
                    if (!it && audition) stop()
                    active = it
                }
                Text("开关对整个语音面板生效，音色按来源分别保存。", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (active) {
                    PaymentChoiceRow("预设", recipe.preset(), presets, canEdit) { id ->
                        if (id != VoiceHiFi.CUSTOM) recipe = VoiceHiFi.preset(id)
                        else custom?.let { recipe = it } ?: manual()
                    }
                    recipe.levels().forEachIndexed { index, level ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(controls[index], Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                            Text("$level%", color = MaterialTheme.colorScheme.primary)
                        }
                        Slider(level.toFloat(), { manual(index, it.roundToInt()) },
                            Modifier.semantics { contentDescription = controls[index] }, enabled = canEdit, valueRange = 0f..100f)
                    }
                    PaymentSwitchRow("防爆音", recipe.limiter(), canEdit) { manual(limiter = it) }
                    HorizontalDivider()
                    if (names.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(enabled = canEdit && !audition && sample > 0, onClick = { sample-- },
                                modifier = Modifier.semantics { contentDescription = "上一条" }) { Text("‹") }
                            Text(names[sample], Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            IconButton(enabled = canEdit && !audition && sample < names.lastIndex, onClick = { sample++ },
                                modifier = Modifier.semantics { contentDescription = "下一条" }) { Text("›") }
                        }
                        FilledTonalButton(onClick = {
                            if (audition) stop() else { comparing = true; compare(sample, recipe) }
                        }, enabled = canEdit, modifier = Modifier.fillMaxWidth()) {
                            Text(when { busy -> "准备中…"; audition -> "停止试听"; else -> "对比试听 · 原音 → HiFi" })
                        }
                        Text("同一开头各最多 12 秒，先原音，后 HiFi。均按发送格式试听，不发送。",
                            style = MaterialTheme.typography.bodySmall)
                    } else Text(if (song) "先搜索歌曲，再来对比试听。" else "当前分组没有可试听的语音。")
                    TextButton(enabled = canEdit, onClick = {
                        recipe = VoiceHiFi.preset(if (song) 2 else 0)
                        custom = null
                    }) { Text("恢复默认音色") }
                }
                if (error) Text("音质设置未保存，请重试", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = { cancel() }) { Text(if (busy) "取消并关闭面板" else "取消") }
        },
        confirmButton = { Button(enabled = canEdit, onClick = { save() }) { Text(if (saving) "保存中…" else "完成") } },
    )
}

private fun VoiceHiFi.levels() = intArrayOf(noise(), clarity(), bass(), air(), dynamics())
