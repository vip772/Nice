package com.nice.mm.ui.xiaowei

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nice.mm.runtime.config.QuoteXiaoweiProtocol as P
import kotlin.math.min
import kotlin.math.roundToInt

internal data class QuoteXiaoweiUiState(
    val status: Int = P.PREPARING,
    val revision: Int = -1,
    val textReply: Boolean = false,
    val message: String = "正在连接微信…",
    val prompt: String = "",
    val textSource: Boolean = false,
    val question: String = "",
    val answer: String = "",
    val original: QuotePreview? = null,
    val result: QuotePreview? = null,
    val decoding: Boolean = false,
    val sendAttempted: Boolean = false,
) {
    val canCheckImage: Boolean get() = !textSource && status == P.PROCESSING && answer.isNotBlank() && !sendAttempted
    val canSend: Boolean get() = !sendAttempted && when (status) {
        P.PROCESSING -> textReply && answer.isNotBlank() && result == null
        P.READY -> (textSource || original != null) && result != null && !decoding
        else -> false
    }
}

/** A Nice image work window, owned by its Activity; all actions are explicit callbacks. */
@Composable
internal fun QuoteXiaoweiWindow(state: QuoteXiaoweiUiState, onSend: () -> Unit, onClose: () -> Unit,
                               onDrawn: () -> Unit, onCheckImage: () -> Unit) {
    BoxWithConstraints(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = .32f))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClose)
            .safeDrawingPadding().padding(horizontal = 20.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        val imageHeight = (maxHeight * .5f).coerceIn(120.dp, 420.dp)
        Surface(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(max = maxHeight)
                .drawWithContent { drawContent(); onDrawn() }
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = {}),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 6.dp,
        ) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("引用问小薇", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onClose) { Text("关闭") }
                }
                Column(
                    Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (state.prompt.isNotBlank()) Text(state.prompt, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (state.textSource && state.question.isNotBlank()) {
                        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                Text("引用原文", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Text(state.question, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    if (state.answer.isNotBlank()) {
                        Text("小薇的回答", style = MaterialTheme.typography.titleMedium)
                        SelectionContainer { Text(state.answer, style = MaterialTheme.typography.bodyLarge) }
                    }
                    if (!state.textSource || state.result != null) {
                        Box(Modifier.fillMaxWidth().height(imageHeight).clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest), contentAlignment = Alignment.Center) {
                            val original = state.original
                            if (original != null) QuoteImageComparison(original, state.result)
                            else if (state.textSource && state.result != null) QuoteImageComparison(state.result, null, true)
                            else if (state.status == P.FAILED) Text("图片预览不可用", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            else CircularProgressIndicator()
                        }
                    }
                    if (state.original != null && state.result != null) Text("向左拖看改后，向右拖看改前", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if ((state.status in P.PREPARING..P.PROCESSING && state.answer.isBlank()) || state.status == P.SENDING || state.decoding)
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(state.message, style = MaterialTheme.typography.bodyMedium,
                            color = if (state.status == P.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (state.canCheckImage) TextButton(onClick = onCheckImage, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("检查结果图")
                }
                if (!state.textSource || state.result != null || state.textReply || state.sendAttempted) Button(onClick = onSend, enabled = state.canSend,
                    modifier = Modifier.fillMaxWidth().padding(20.dp).heightIn(min = 48.dp)) {
                    Text(when {
                        state.sendAttempted && state.status != P.FAILED -> "已请求发送"
                        state.textReply && !state.textSource -> "发送当前文字"
                        else -> "发送"
                    })
                }
            }
        }
    }
}

/** Before occupies the left side: decreasing the divider exposes more of the real result. */
@Composable
private fun QuoteImageComparison(original: QuotePreview, result: QuotePreview?, generated: Boolean = false) {
    // A displayed image holds a separate reference until Compose removes its drawing node.
    DisposableEffect(original, result) {
        original.retain()
        result?.retain()
        onDispose { original.close(); result?.close() }
    }
    val before = remember(original) { original.bitmap.asImageBitmap() }
    val after = remember(result) { result?.bitmap?.asImageBitmap() }
    var divider by remember(result) { mutableFloatStateOf(.5f) }
    val line = MaterialTheme.colorScheme.primary
    val handle = MaterialTheme.colorScheme.primaryContainer
    val onHandle = MaterialTheme.colorScheme.onPrimaryContainer
    var gestures: Modifier = Modifier
    if (after != null) gestures = gestures
        .semantics {
            contentDescription = "改前改后图片对比，向左调看改后，向右调看改前"
            progressBarRangeInfo = ProgressBarRangeInfo(divider, 0f..1f)
            setProgress { value -> if (value.isFinite()) { divider = value.coerceIn(0f, 1f); true } else false }
        }
        .pointerInput(result) {
            detectHorizontalDragGestures(
                onDragStart = { if (size.width > 0) divider = (it.x / size.width).coerceIn(0f, 1f) },
                onHorizontalDrag = { change, delta ->
                    change.consume()
                    if (size.width > 0) divider = (divider + delta / size.width).coerceIn(0f, 1f)
                },
            )
        }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize().then(gestures)) {
            if (after == null) fitted(before)
            else {
                fitted(after)
                val x = size.width * divider
                clipRect(right = x) { fitted(before) }
                drawLine(line, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
                drawCircle(handle, radius = 19.dp.toPx(), center = Offset(x, size.height / 2f))
                val y = size.height / 2f
                val gap = 5.dp.toPx()
                val arrow = 4.dp.toPx()
                drawLine(onHandle, Offset(x - gap + arrow, y - arrow), Offset(x - gap, y), 2.dp.toPx())
                drawLine(onHandle, Offset(x - gap, y), Offset(x - gap + arrow, y + arrow), 2.dp.toPx())
                drawLine(onHandle, Offset(x + gap - arrow, y - arrow), Offset(x + gap, y), 2.dp.toPx())
                drawLine(onHandle, Offset(x + gap, y), Offset(x + gap - arrow, y + arrow), 2.dp.toPx())
            }
        }
        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            ComparisonLabel(if (generated) "结果图" else if (after == null) "原图" else "改前")
            if (after != null) ComparisonLabel("改后")
        }
    }
}

@Composable
private fun ComparisonLabel(text: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = .9f), shape = RoundedCornerShape(8.dp)) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}

private fun DrawScope.fitted(image: ImageBitmap) {
    val scale = min(size.width / image.width, size.height / image.height)
    val width = (image.width * scale).roundToInt().coerceAtLeast(1)
    val height = (image.height * scale).roundToInt().coerceAtLeast(1)
    drawImage(image, dstOffset = IntOffset(((size.width - width) / 2f).roundToInt(), ((size.height - height) / 2f).roundToInt()),
        dstSize = IntSize(width, height))
}
