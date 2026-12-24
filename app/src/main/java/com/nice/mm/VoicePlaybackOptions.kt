package com.nice.mm

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nice.mm.core.feature.VoicePlaybackTakeoverSettings as Takeover
import com.nice.mm.core.feature.VoicePreviewSettings
import com.nice.mm.runtime.config.ConfigStore
import com.nice.mm.runtime.host.voice.FloatingVoiceBallet
import com.nice.mm.runtime.host.voice.drawVoiceIconFace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Owned by the preview window, so navigating back from the style picker keeps the player and edits. */
internal class VoicePlaybackOptions {
    var editing by mutableStateOf(false)
    var ready by mutableStateOf(false); private set
    var saving by mutableStateOf(false); private set
    var takeover by mutableStateOf(false); private set
    var floating by mutableStateOf(false); private set
    var style by mutableStateOf(Takeover.ICON); private set
    var error by mutableStateOf(""); private set

    suspend fun load(context: Context) {
        try {
            val values = withContext(Dispatchers.IO) { ConfigStore(context).read() }
            takeover = values[Takeover.ENABLED.id()] == true
            floating = values[Takeover.FLOATING.id()] == true
            style = Takeover.styleIn(values)
            ready = values[VoicePreviewSettings.ENABLED.id()] == true
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { error = "无法读取播放设置" }
    }

    suspend fun save(context: Context, key: String, value: Any) {
        if (!ready || saving) return
        saving = true
        try {
            withContext(Dispatchers.IO) {
                val store = ConfigStore(context)
                if (key == Takeover.STYLE.id()) store.updateAll(Takeover.styleUpdate(value as String))
                else store.update(key, value)
            }
            when (key) {
                Takeover.ENABLED.id() -> takeover = value as Boolean
                Takeover.FLOATING.id() -> floating = value as Boolean
                Takeover.STYLE.id() -> style = value as String
            }
            error = ""
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { error = "播放设置未保存，请重试" }
        finally { saving = false }
    }
}

@Composable
internal fun PlaybackTakeoverRow(options: VoicePlaybackOptions, save: (String, Any) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerHigh) {
        Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 52.dp).clickable(enabled = options.ready) {
                options.editing = true
            }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Takeover.TITLE, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Icon(Icons.Outlined.ChevronRight, "悬浮播放设置", tint = colors.onSurfaceVariant)
            }
            Switch(options.takeover, { save(Takeover.ENABLED.id(), it) }, enabled = options.ready && !options.saving)
        }
    }
    PlaybackOptionError(options.error)
}

@Composable
internal fun FloatingPlaybackMenu(options: VoicePlaybackOptions, save: (String, Any) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { options.editing = false }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回语音预览")
            }
            Text(Takeover.TITLE, style = MaterialTheme.typography.titleMedium)
        }
        Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerHigh) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("悬浮播放", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(options.floating, { save(Takeover.FLOATING.id(), it) }, enabled = !options.saving)
            }
        }
        if (options.floating) {
            Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StyleCard(Modifier.weight(1f), Takeover.ICON, "悬浮图标", options, save)
                    StyleCard(Modifier.weight(1f), Takeover.CAPSULE, "悬浮胶囊", options, save)
                }
                StyleCard(Modifier.fillMaxWidth(), Takeover.BALLET, "原神启动", options, save)
            }
        }
        PlaybackOptionError(options.error)
    }
}

@Composable
private fun StyleCard(modifier: Modifier, style: String, label: String, options: VoicePlaybackOptions,
                      save: (String, Any) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val selected = options.style == style
    Surface(modifier, shape = MaterialTheme.shapes.medium,
        color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant)) {
        Column(Modifier.selectable(selected, enabled = !options.saving, role = Role.RadioButton) {
            if (!selected) save(Takeover.STYLE.id(), style)
        }.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(if (style == Takeover.BALLET) 130.dp else 64.dp),
                contentAlignment = Alignment.Center) { FloatingPlaybackSample(style) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(18.dp).border(1.5.dp, if (selected) colors.primary else colors.outline, CircleShape)) {
                    if (selected) Icon(Icons.Filled.Check, null,
                        Modifier.fillMaxSize().background(colors.primary, CircleShape).padding(2.dp), tint = colors.onPrimary)
                }
                Text(label, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun PlaybackOptionError(error: String) {
    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun SampleClose(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Icon(Icons.Filled.Close, null, modifier.size(16.dp).background(colors.inverseSurface, CircleShape)
        .border(1.dp, colors.inverseOnSurface, CircleShape).padding(3.dp), tint = colors.inverseOnSurface)
}

@Composable
private fun FloatingPlaybackSample(style: String) {
    val colors = MaterialTheme.colorScheme
    if (style == Takeover.BALLET) {
        val assets = LocalContext.current.assets
        val preview by produceState<FloatingVoiceBallet?>(null, assets) {
            value = withContext(Dispatchers.IO) {
                try {
                    assets.open(FloatingVoiceBallet.ASSET).use { FloatingVoiceBallet.read(it, true) }
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { null }
            }
        }
        val ballet = preview ?: return
        Canvas(Modifier.widthIn(max = FloatingVoiceBallet.WIDTH.dp).fillMaxWidth()
            .aspectRatio(FloatingVoiceBallet.WIDTH.toFloat() / FloatingVoiceBallet.HEIGHT)) {
            val canvas = drawContext.canvas.nativeCanvas
            canvas.save()
            canvas.scale(size.width / FloatingVoiceBallet.WIDTH, size.height / FloatingVoiceBallet.HEIGHT)
            ballet.draw(canvas, false, 0L)
            canvas.restore()
        }
        return
    }
    if (style == Takeover.ICON) {
        val fill = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val canvas = drawContext.canvas.nativeCanvas
                canvas.save()
                canvas.scale(size.width / 52f, size.height / 52f)
                canvas.drawVoiceIconFace(fill, colors.primary.toArgb())
                canvas.restore()
            }
            Icon(Icons.Filled.PlayArrow, null, Modifier.size(24.dp), tint = colors.onPrimary)
            SampleClose(Modifier.align(Alignment.TopEnd))
        }
        return
    }
    val stroke = Brush.linearGradient(listOf(colors.primary, colors.tertiary, colors.secondary, colors.primary))
    Row(Modifier.widthIn(max = 142.dp).fillMaxWidth().height(38.dp).background(colors.surface, CircleShape)
        .border(2.dp, stroke, CircleShape).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp), tint = colors.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(colors.outlineVariant, CircleShape)) {
                Box(Modifier.fillMaxWidth(.4f).fillMaxHeight().background(colors.primary, CircleShape))
            }
            Text("0:12 / 0:30", color = colors.onSurface, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        SampleClose()
    }
}
