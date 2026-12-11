package com.nice.mm

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nice.mm.runtime.config.EmojiChoiceProtocol

private val EmojiMemberRowHeight = 52.dp
private const val VisibleEmojiMembers = 6

@Composable
internal fun EmojiMemberPicker(
    labels: Array<String>?,
    aliases: Array<String>?,
    failed: Boolean,
    onAll: () -> Unit,
    onSend: (IntArray) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selected by remember(labels) { mutableStateOf(emptySet<Int>()) }
    val ready = labels != null && aliases != null
    val matches = remember(labels, aliases, query) {
        if (labels != null && aliases != null) EmojiChoiceProtocol.matchingRows(labels, aliases, query) else emptyList()
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss
        ))
        Box(
            Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(Modifier.widthIn(max = 420.dp).fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it.take(EmojiChoiceProtocol.NAME_CHARS) },
                        label = { Text("搜索群成员") }, enabled = ready, singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (matches.isEmpty()) {
                        Text(
                            if (failed) "群成员未就绪或超过艾特上限，表情未发送"
                            else if (!ready) "正在读取群成员…" else "没有匹配的群成员",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (labels != null) {
                        LazyColumn(
                            Modifier.weight(1f, fill = false).fillMaxWidth()
                                .heightIn(max = EmojiMemberRowHeight * VisibleEmojiMembers)
                        ) {
                            items(matches, key = { it }) { index ->
                                val checked = index in selected
                                Row(
                                    Modifier.fillMaxWidth().height(EmojiMemberRowHeight)
                                        .toggleable(checked, role = Role.Checkbox) {
                                            selected = if (it) selected + index else selected - index
                                        }.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Checkbox(checked, onCheckedChange = null)
                                    Text(labels[index], maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onAll, enabled = ready && selected.isEmpty(), modifier = Modifier.weight(1f)) {
                            Text("全体")
                        }
                        Button(onClick = { onSend(selected.toIntArray()) }, enabled = ready && selected.isNotEmpty(),
                            modifier = Modifier.weight(1f)) { Text("发送") }
                    }
                }
            }
        }
    }
}