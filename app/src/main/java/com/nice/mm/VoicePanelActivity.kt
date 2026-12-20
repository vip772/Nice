package com.nice.mm

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nice.mm.core.feature.VoicePanelSettings as S
import com.nice.mm.runtime.config.ReceiverTransport
import com.nice.mm.runtime.config.VoicePanelProtocol as P
import com.nice.mm.runtime.host.monet.MonetUiTheme
import com.nice.mm.ui.choice.CapsuleChoiceOverlay
import com.nice.mm.ui.choice.CapsuleChoices
import com.nice.mm.ui.theme.NiceTheme
import java.lang.ref.WeakReference

/** Only display names and revision-scoped indices. The host owns both media and recipient. */
class VoicePanelActivity : ComponentActivity() {
    private data class Page(val revision: Int, val pick: Boolean, val groups: List<String>,
                            val group: Int, val rows: List<String>)
    private var page by mutableStateOf<Page?>(null)
    private var pending by mutableStateOf(true)
    private var receiver: ResultReceiver? = null
    private var ended = false
    private val session = HostSession(this) { close(false) }
    private val main = Handler(Looper.getMainLooper())
    private val timeout = Runnable { close(true) }

    private class Updates(activity: VoicePanelActivity) : ResultReceiver(activity.main) {
        private val owner = WeakReference(activity)
        override fun onReceiveResult(code: Int, data: Bundle?) {
            val activity = owner.get() ?: return
            if (activity.ended) return
            try {
                if (code == P.CONTENT && data != null) activity.update(data)
                else activity.close(false)
            } catch (_: RuntimeException) { activity.close(true) }
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            receiver = intent.getParcelableExtra(P.RECEIVER)
            val host = receiver ?: return close(false)
            if (!session.attach(intent)) return
            window.setBackgroundDrawableResource(android.R.color.transparent)
            val theme = MonetUiTheme.fromIntent(intent)
            setContent {
                NiceTheme(theme) {
                    BackHandler { close(true) }
                    val current = page
                    when {
                        pending && (current == null || current.pick) -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                            CircularProgressIndicator()
                        }
                        current == null -> Unit
                        current.pick -> CapsuleChoiceOverlay(
                            choices = remember(current.groups) { CapsuleChoices.quickReplies(current.groups) },
                            onSelect = { request(current, P.COLLECT, it) }, onDismiss = { close(true) },
                        )
                        else -> Panel(current)
                    }
                }
            }
            main.postDelayed(timeout, 20_000)
            host.send(P.READY, Bundle().apply { putParcelable(P.RECEIVER, ReceiverTransport.remote(Updates(this@VoicePanelActivity))) })
        } catch (_: RuntimeException) { close(true) }
    }

    private fun update(data: Bundle) {
        if (!session.check()) return
        val revision = data.getInt(P.REVISION)
        if (revision <= (page?.revision ?: 0)) return
        val groups = data.getStringArrayList(P.GROUPS) ?: return close(true)
        val rows = data.getStringArrayList(P.ROWS) ?: return close(true)
        val group = data.getInt(P.GROUP, -1)
        val pick = data.getBoolean(P.PICK)
        if (groups.size !in 1..S.MAX_GROUPS || group !in groups.indices || rows.size > S.MAX_ROWS ||
            groups.any { it.length !in 1..255 } || rows.any { it.length !in 1..255 } || pick && rows.isNotEmpty()) return close(true)
        main.removeCallbacks(timeout)
        page = Page(revision, pick, groups, group, rows)
        pending = false
        data.getString(P.NOTE)?.takeIf { it.isNotBlank() }?.let { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() }
    }

    private fun request(current: Page, action: Int, index: Int, name: String? = null) {
        if (ended || pending || page !== current || !session.check()) return
        pending = true
        main.postDelayed(timeout, 60_000)
        receiver?.send(action, Bundle().apply {
            putInt(P.REVISION, current.revision)
            putInt(P.INDEX, index)
            if (name != null) putString(P.NAME, name)
        })
    }

    @Composable private fun Panel(current: Page) {
        var editing by remember(current.revision) { mutableIntStateOf(-1) }
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, null) { close(true) })
            Surface(Modifier.padding(12.dp).widthIn(max = 560.dp).fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(current.groups) { i, label ->
                                FilterChip(selected = i == current.group, enabled = !pending,
                                    onClick = { if (i != current.group) request(current, P.SELECT_GROUP, i) },
                                    label = { Text(label, Modifier.widthIn(max = 168.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) })
                            }
                        }
                        TextButton(onClick = { close(true) }) { Text("关闭") }
                    }
                    if (pending) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (current.rows.isEmpty()) {
                        Text("此分组暂无语音", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else key(current.group) {
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 56.dp * 5)) {
                            itemsIndexed(current.rows) { index, file ->
                                Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(file, Modifier.weight(1f).padding(start = 6.dp), maxLines = 1,
                                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                                    TextButton(enabled = !pending, onClick = { editing = index }) { Text("重命名") }
                                    FilledTonalButton(enabled = !pending, onClick = { request(current, P.SEND, index) },
                                        contentPadding = PaddingValues(horizontal = 16.dp)) { Text("发送") }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (editing in current.rows.indices) {
            val index = editing
            val file = current.rows[index]
            var name by remember(index) { mutableStateOf(file.substringBeforeLast('.')) }
            AlertDialog(onDismissRequest = { editing = -1 }, title = { Text("重命名") },
                text = { OutlinedTextField(value = name, onValueChange = { if (it.length <= 255) name = it },
                    singleLine = true, label = { Text("文件名") }, suffix = { Text("." + file.substringAfterLast('.')) }) },
                confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = {
                    editing = -1
                    request(current, P.RENAME, index, name)
                }) { Text("确定") } },
                dismissButton = { TextButton(onClick = { editing = -1 }) { Text("取消") } })
        }
    }

    private fun close(cancel: Boolean) {
        if (ended) return
        ended = true
        main.removeCallbacksAndMessages(null)
        val previous = receiver
        receiver = null
        page = null
        pending = false
        if (cancel) previous?.send(P.CANCEL, null)
        finish()
    }
    override fun onResume() { super.onResume(); session.check() }
    override fun onStop() { close(true); super.onStop() }
    override fun onDestroy() { close(true); session.close(); super.onDestroy() }
}
