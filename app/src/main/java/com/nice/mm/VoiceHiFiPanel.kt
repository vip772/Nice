package com.nice.mm

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
    val colors = MaterialTheme.colorScheme
    HiFiFrame(song, onDismiss = { cancel() }) {
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            StudioSection(highlight = active) {
                PaymentSwitchRow("发送前增强", active, canEdit) {
                    if (!it && audition) stop()
                    active = it
                }
                Text("所有来源共用开关，音色分别保存。", Modifier.padding(bottom = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (active) {
                StudioSection {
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
                    StudioSection {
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
                        Text("同一开头各最多 12 秒，先原音，后 HiFi。均按发送格式试听，不发送。",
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
            FilledTonalButton(onClick = { cancel() }, enabled = !saving,
                modifier = Modifier.weight(if (busy) 1.7f else 1f).heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                colors = ButtonDefaults.filledTonalButtonColors(colors.surfaceContainerHighest, colors.onSurface)) {
                Text(if (busy) "取消并关闭面板" else "取消", textAlign = TextAlign.Center)
            }
            StudioButton(if (saving) "保存中…" else "完成", Modifier.weight(1f), canEdit) { save() }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HiFiFrame(song: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val inner = RoundedCornerShape(26.dp)
    val rim = Brush.linearGradient(listOf(
        lerp(colors.surfaceBright, Color.White, .50f), lerp(colors.surfaceBright, colors.primary, .30f),
        lerp(colors.outlineVariant, colors.primary, .35f), lerp(colors.outline, colors.scrim, .4f),
    ))
    val panel = Brush.linearGradient(listOf(
        lerp(colors.surfaceContainerLow, colors.primaryContainer, .24f),
        colors.surfaceContainerLow, colors.surfaceContainer,
    ))
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Size the actual dialog content, keeping the surrounding margins outside its hit area.
        BoxWithConstraints {
            Surface(
                modifier = Modifier.sizeIn(maxWidth = minOf(460.dp, maxWidth * .92f), maxHeight = maxHeight * .95f)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(28.dp), shadowElevation = 12.dp, border = BorderStroke(2.dp, rim),
            ) {
                Column(Modifier.padding(2.dp).background(panel, inner).border(1.dp, bevel(), inner).padding(1.dp)) {
                    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(14.dp), color = colors.primary, shadowElevation = 3.dp) {
                            Icon(Icons.Outlined.GraphicEq, null, Modifier.size(44.dp).background(bevel()).padding(9.dp),
                                tint = colors.onPrimary)
                        }
                        Spacer(Modifier.width(12.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("HiFi 音质", Modifier.align(Alignment.CenterVertically).semantics { heading() },
                                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            Surface(Modifier.align(Alignment.CenterVertically), shape = CircleShape,
                                color = colors.primaryContainer, border = BorderStroke(1.dp, colors.primary.copy(alpha = .16f))) {
                                Text(if (song) "歌单" else "本地与收藏", Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelMedium, color = colors.onPrimaryContainer)
                            }
                        }
                    }
                    content()
                }
            }
        }
    }
}

@Composable
private fun bevel(): Brush {
    val shadow = MaterialTheme.colorScheme.scrim
    return remember(shadow) {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = .22f), Color.Transparent, shadow.copy(alpha = .10f)))
    }
}

@Composable
private fun StudioSection(highlight: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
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
private fun ToneDeck(content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    // Reverse the light direction on the lip so all five controls sit in one recessed well.
    val lip = Brush.linearGradient(listOf(colors.scrim.copy(alpha = .20f), colors.outlineVariant, colors.surfaceBright))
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
    Button(onClick = onClick, enabled = enabled, modifier = modifier, colors = colors, shape = CircleShape,
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 3.dp, pressedElevation = 1.dp),
        contentPadding = PaddingValues(0.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).then(if (enabled) Modifier.background(bevel()) else Modifier)
            .padding(horizontal = 10.dp, vertical = 10.dp), horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, textAlign = TextAlign.Center)
        }
    }
}

private fun VoiceHiFi.levels() = intArrayOf(noise(), clarity(), bass(), air(), dynamics())

/** The thumb scales in its own layer: the pointer range stays fixed while dragging. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToneSlider(label: String, icon: ImageVector, level: Int, enabled: Boolean, change: (Int) -> Unit) {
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
    Slider(
        value = level.toFloat(), onValueChange = { change(it.roundToInt()) }, valueRange = 0f..100f,
        enabled = enabled, interactionSource = interactions,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics {
            contentDescription = label
            stateDescription = "$level%"
        },
        thumb = {
            val dragged by interactions.collectIsDraggedAsState()
            val scale by animateFloatAsState(if (dragged) 1.14f else 1f, tween(100), label = "HiFi thumb")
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
            // A single inset channel, filled from layout start up to the thumb centre.
            Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(groove)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(state.value / 100f).background(fill))
            }
        },
    )
}
