package com.nice.mm

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nice.mm.core.feature.VoiceHiFi
import com.nice.mm.core.feature.VoicePanelSettings as S
import com.nice.mm.runtime.config.ConfigStore
import com.nice.mm.ui.NiceDialogButton
import com.nice.mm.ui.NiceDialogFrame
import com.nice.mm.ui.NiceDialogHeader
import com.nice.mm.ui.NiceDialogSection
import com.nice.mm.ui.NiceDialogSlider
import com.nice.mm.ui.PaymentChoiceRow
import com.nice.mm.ui.PaymentSwitchRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val presets = listOf("自然通透", "人声清晰", "音乐增强", "温暖醇厚", "纯净降噪", "自定义")
private val controls = listOf(
    "智能降噪" to Icons.Outlined.NoiseControlOff,
    "人声清晰" to Icons.Outlined.MicNone,
    "低频增强" to Icons.Outlined.Speaker,
    "高频通透" to Icons.Outlined.Waves,
    "动态均衡" to Icons.Outlined.Equalizer,
)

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
    playing: Boolean, rates: String, compare: (Int, VoiceHiFi) -> Unit, stop: () -> Unit,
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
    val colors = MaterialTheme.colorScheme
    NiceDialogFrame(onDismissRequest = { cancel() }) { body ->
        HiFiHeader(song)
        Column(
            body.fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            NiceDialogSection(highlight = active) {
                PaymentSwitchRow("发送前增强", active, canEdit) {
                    if (!it && audition) stop()
                    active = it
                }
                Text("所有来源共用开关，音色分别保存。", Modifier.padding(bottom = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (active) {
                NiceDialogSection {
                    PaymentChoiceRow("预设", recipe.preset(), presets, canEdit) { id ->
                        if (id != VoiceHiFi.CUSTOM) recipe = VoiceHiFi.preset(id)
                        else custom?.let { recipe = it } ?: manual()
                    }
                }
                ToneDeck {
                    recipe.levels().forEachIndexed { index, level ->
                        val (label, icon) = controls[index]
                        ToneSlider(label, icon, level, canEdit) { manual(index, it) }
                    }
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = .55f))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.GppGood, null, Modifier.size(18.dp), tint = colors.primary)
                        Spacer(Modifier.width(8.dp))
                        PaymentSwitchRow("防爆音", recipe.limiter(), canEdit) { manual(limiter = it) }
                    }
                }
                if (names.isNotEmpty()) {
                    NiceDialogSection {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(enabled = canEdit && !audition && sample > 0, onClick = { sample-- }) {
                                Icon(Icons.Outlined.ChevronLeft, "上一条")
                            }
                            Text(names[sample], Modifier.weight(1f), maxLines = 2,
                                textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                            IconButton(enabled = canEdit && !audition && sample < names.lastIndex, onClick = { sample++ }) {
                                Icon(Icons.Outlined.ChevronRight, "下一条")
                            }
                        }
                        StudioButton(
                            text = when { busy -> "准备中…"; audition -> "停止试听"; else -> "对比试听 · 原音 → HiFi" },
                            icon = if (audition && !busy) Icons.Outlined.Stop else Icons.Outlined.Headphones,
                            modifier = Modifier.fillMaxWidth(), enabled = canEdit,
                            colors = ButtonDefaults.buttonColors(colors.primaryContainer, colors.onPrimaryContainer),
                        ) {
                            if (audition) stop() else { comparing = true; compare(sample, recipe) }
                        }
                        Text(if (audition && rates.isNotEmpty()) rates
                            else "同一开头各最多 12 秒，先原音，后 HiFi。均按发送格式试听，不发送。",
                            Modifier.padding(vertical = 10.dp), style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                    }
                } else {
                    Text(if (song) "先搜索歌曲，再来对比试听。" else "当前分组没有可试听的语音。",
                        color = colors.onSurfaceVariant)
                }
                OutlinedButton(enabled = canEdit, onClick = {
                    recipe = VoiceHiFi.preset(if (song) 2 else 0)
                    custom = null
                }) {
                    Icon(Icons.Outlined.Restore, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("恢复默认音色")
                }
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant.copy(alpha = .6f))
        if (error) Text("音质设置未保存，请重试", Modifier.padding(start = 18.dp, top = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }, color = colors.error)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            NiceDialogButton(onClick = { cancel() }, enabled = !saving, secondary = true,
                modifier = Modifier.weight(if (busy) 1.7f else 1f)) {
                Text(if (busy) "取消并关闭面板" else "取消", textAlign = TextAlign.Center)
            }
            StudioButton(if (saving) "保存中…" else "完成", Modifier.weight(1f), canEdit) { save() }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HiFiHeader(song: Boolean) {
    val colors = MaterialTheme.colorScheme
    NiceDialogHeader(Icons.Outlined.GraphicEq) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("HiFi 音质", Modifier.align(Alignment.CenterVertically),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Surface(Modifier.align(Alignment.CenterVertically), shape = CircleShape,
                color = colors.primaryContainer, border = BorderStroke(1.dp, colors.primary.copy(alpha = .16f))) {
                Text(if (song) "歌单" else "本地与收藏", Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium, color = colors.onPrimaryContainer)
            }
        }
    }
}

@Composable
private fun ToneDeck(content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val lip = lerp(colors.outlineVariant, colors.outline, .26f)
    val inset = Brush.verticalGradient(0f to colors.scrim.copy(alpha = .07f), .10f to Color.Transparent, 1f to Color.Transparent)
    Surface(shape = RoundedCornerShape(20.dp), color = colors.surfaceContainer, contentColor = colors.onSurface,
        border = BorderStroke(1.dp, lip)) {
        Column(Modifier.fillMaxWidth().background(inset).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
            content = content)
    }
}

@Composable
private fun StudioButton(
    text: String, modifier: Modifier, enabled: Boolean, icon: ImageVector? = null,
    colors: ButtonColors = ButtonDefaults.buttonColors(), onClick: () -> Unit,
) {
    NiceDialogButton(onClick, modifier, enabled, colors = colors) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, textAlign = TextAlign.Center)
    }
}

private fun VoiceHiFi.levels() = intArrayOf(noise(), clarity(), bass(), air(), dynamics())

@Composable
private fun ToneSlider(label: String, icon: ImageVector, level: Int, enabled: Boolean, change: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val accent = if (enabled) colors.primary else colors.onSurface.copy(alpha = .38f)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = accent)
        Text(label, Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.labelLarge)
        Surface(shape = CircleShape, color = colors.surfaceContainerLow, shadowElevation = 1.dp,
            border = BorderStroke(1.dp, colors.primary.copy(alpha = .14f))) {
            Text("$level%", Modifier.widthIn(min = 50.dp).padding(horizontal = 9.dp, vertical = 3.dp),
                color = accent, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
        }
    }
    NiceDialogSlider(
        value = level.toFloat(), onValueChange = { change(it.roundToInt()) }, valueRange = 0f..100f,
        enabled = enabled, modifier = Modifier.semantics {
            contentDescription = label
            stateDescription = "$level%"
        },
    )
}
