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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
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

/** Only display names, song indices and revision-scoped actions cross the window boundary. */
class VoicePanelActivity : ComponentActivity() {
    private data class Song(val title: String, val artist: String)
    private data class Page(
        val revision: Int,
        val pick: Boolean,
        val groups: List<String>,
        val group: Int,
        val rows: List<String>,
        val playlist: Boolean,
        val query: String,
        val renameable: Boolean,
        val songs: List<Song>,
    )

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
            if (!session.attach(intent)) return close(false)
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
                            onSelect = { request(current, P.COLLECT, it) },
                            onDismiss = { close(true) },
                        )
                        else -> Panel(current)
                    }
                }
            }
            main.postDelayed(timeout, 20_000)
            host.send(P.READY, Bundle().apply {
                putParcelable(P.RECEIVER, ReceiverTransport.remote(Updates(this@VoicePanelActivity)))
            })
        } catch (_: RuntimeException) { close(true) }
    }

    private fun update(data: Bundle) {
        if (!session.check()) return
        val revision = data.getInt(P.REVISION)
        if (revision <= (page?.revision ?: 0)) return
        val groups = data.getStringArrayList(P.GROUPS) ?: return close(true)
        val rows = data.getStringArrayList(P.ROWS) ?: return close(true)
        val songNames = data.getStringArrayList(P.SONGS) ?: arrayListOf()
        val artists = data.getStringArrayList(P.ARTISTS) ?: arrayListOf()
        val group = data.getInt(P.GROUP, -1)
        val pick = data.getBoolean(P.PICK)
        val playlist = data.getBoolean(P.PLAYLIST)
        val query = data.getString(P.QUERY).orEmpty()
        if (groups.size !in 1..(S.MAX_GROUPS + if (pick) 0 else 1) ||
            rows.size > S.MAX_ROWS || songNames.size > S.MAX_SONGS || artists.size != songNames.size ||
            group !in groups.indices || query.length > 255 ||
            groups.any { it.length !in 1..255 } || rows.any { it.length !in 1..255 } ||
            songNames.any { it.length !in 1..255 } || artists.any { it.length > 255 } ||
            pick && playlist || !pick && groups.firstOrNull() != "歌单" ||
            !pick && playlist != (group == 0) || playlist && rows.isNotEmpty() || !playlist && songNames.isNotEmpty()
        ) return close(true)
        main.removeCallbacks(timeout)
        val songs = songNames.mapIndexed { index, title -> Song(title, artists[index]) }
        page = Page(
            revision = revision,
            pick = pick,
            groups = groups,
            group = group,
            rows = rows,
            playlist = playlist,
            query = query,
            renameable = data.getBoolean(P.RENAMEABLE),
            songs = songs,
        )
        pending = false
        data.getString(P.NOTE)?.takeIf { it.isNotBlank() }?.let {
            Toast.makeText(this, it, Toast.LENGTH_SHORT).show()
        }
    }

    private fun request(current: Page, action: Int, index: Int, name: String? = null, query: String? = null) {
        if (ended || pending || page !== current || !session.check()) return
        pending = true
        main.postDelayed(timeout, 60_000)
        receiver?.send(action, Bundle().apply {
            putInt(P.REVISION, current.revision)
            putInt(P.INDEX, index)
            name?.let { putString(P.NAME, it) }
            query?.let { putString(P.QUERY, it) }
        })
    }

    @Composable
    private fun Panel(current: Page) {
        var editing by remember(current.revision) { mutableIntStateOf(-1) }
        var deleting by remember(current.revision) { mutableIntStateOf(-1) }
        var groupDialog by remember(current.revision) { mutableIntStateOf(0) }
        var groupName by remember(current.revision) { mutableStateOf("") }
        var menuExpanded by remember(current.revision) { mutableStateOf(false) }
        var query by remember(current.query, current.playlist) { mutableStateOf(current.query) }
        val focus = LocalFocusManager.current
        val groupScroll = rememberLazyListState()
        LaunchedEffect(current.group, current.groups) {
            val index = current.group - 1
            if (index >= 0 && groupScroll.layoutInfo.visibleItemsInfo.none { it.index == index })
                groupScroll.scrollToItem(index)
        }

        fun openGroupDialog(kind: Int) {
            menuExpanded = false
            groupName = if (kind == 2 && current.group > 0) current.groups[current.group].removeSuffix("/") else ""
            groupDialog = kind
        }

        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.BottomCenter) {
            Box(
                Modifier.matchParentSize().clickable(
                    remember { MutableInteractionSource() }, indication = null,
                ) { close(true) },
            )
            Surface(
                Modifier.padding(12.dp).widthIn(max = 560.dp).fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                tonalElevation = 6.dp,
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(
                            selected = current.playlist,
                            enabled = !pending,
                            onClick = { if (!current.playlist) request(current, P.SELECT_PLAYLIST, 0) },
                            label = { Text(current.groups.first()) },
                        )
                        LazyRow(
                            Modifier.weight(1f).padding(start = 8.dp),
                            state = groupScroll,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(current.groups.size - 1) { index ->
                                FilterChip(
                                    selected = index + 1 == current.group,
                                    enabled = !pending,
                                    onClick = {
                                        if (index + 1 != current.group) {
                                            focus.clearFocus()
                                            request(current, P.SELECT_GROUP, index)
                                        }
                                    },
                                    label = {
                                        Text(
                                            current.groups[index + 1],
                                            Modifier.widthIn(max = 168.dp),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                )
                            }
                        }
                        Box {
                            IconButton(
                                enabled = !pending,
                                onClick = { menuExpanded = true },
                                modifier = Modifier.semantics { contentDescription = "分组管理" },
                            ) {
                                Text("+", style = MaterialTheme.typography.headlineSmall)
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("添加分组") },
                                    onClick = { openGroupDialog(1) },
                                )
                                DropdownMenuItem(
                                    text = { Text("重命名分组") },
                                    enabled = current.renameable && !pending,
                                    onClick = { openGroupDialog(2) },
                                )
                            }
                        }
                    }
                    if (current.playlist) {
                        val submitSearch = {
                            if (query.trim().isBlank()) {
                                Toast.makeText(this@VoicePanelActivity, "请输入歌曲名或歌手", Toast.LENGTH_SHORT).show()
                            } else {
                                focus.clearFocus()
                                request(current, P.SEARCH, -1, query = query)
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                enabled = !pending,
                                value = query,
                                onValueChange = { if (it.length <= 255) query = it },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                label = { Text("搜索 QQ 音乐") },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                            )
                            TextButton(enabled = !pending, onClick = submitSearch) { Text("搜索") }
                        }
                    }
                    if (pending) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (current.playlist) {
                        if (current.songs.isEmpty() || query.trim() != current.query) {
                            Text(
                                if (current.query.isBlank() || query.trim() != current.query) "输入歌曲名或歌手，搜索 QQ 音乐"
                                else "没有可用歌曲",
                                Modifier.padding(16.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else LazyColumn(
                            Modifier.fillMaxWidth().heightIn(max = 64.dp * 5),
                        ) {
                            itemsIndexed(current.songs) { index, song ->
                                Row(
                                    Modifier.fillMaxWidth().height(64.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(
                                        Modifier.weight(1f).padding(start = 6.dp),
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (song.artist.isNotBlank()) Text(
                                            song.artist,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                    TextButton(enabled = !pending, onClick = { request(current, P.PREVIEW_AUDIO, index) }) {
                                        Text("试听")
                                    }
                                    FilledTonalButton(
                                        enabled = !pending,
                                        onClick = { request(current, P.SEND_SONG, index) },
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                    ) { Text("发送") }
                                }
                            }
                        }
                    } else if (current.rows.isEmpty()) {
                        Text("此分组暂无语音", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else LazyColumn(
                        Modifier.fillMaxWidth().heightIn(max = 56.dp * 5),
                    ) {
                        itemsIndexed(current.rows) { index, file ->
                            Row(
                                Modifier.fillMaxWidth().height(56.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    file,
                                    Modifier.weight(1f).clickable(enabled = !pending) { editing = index }
                                        .padding(start = 6.dp, top = 12.dp, bottom = 12.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                TextButton(enabled = !pending, onClick = { deleting = index }) { Text("删除") }
                                TextButton(enabled = !pending, onClick = { request(current, P.PREVIEW_AUDIO, index) }) {
                                    Text("试听")
                                }
                                FilledTonalButton(
                                    enabled = !pending,
                                    onClick = { request(current, P.SEND, index) },
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                ) { Text("发送") }
                            }
                        }
                    }
                }
            }
        }

        if (editing in current.rows.indices) {
            val index = editing
            val file = current.rows[index]
            var name by remember(current.revision, index) { mutableStateOf(file.substringBeforeLast('.')) }
            AlertDialog(
                onDismissRequest = { editing = -1 },
                title = { Text("重命名") },
                text = {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= 255) name = it },
                        singleLine = true,
                        label = { Text("文件名") },
                        suffix = { Text("." + file.substringAfterLast('.')) },
                    )
                },
                confirmButton = {
                    TextButton(enabled = name.isNotBlank(), onClick = {
                        editing = -1
                        request(current, P.RENAME, index, name)
                    }) { Text("确定") }
                },
                dismissButton = { TextButton(onClick = { editing = -1 }) { Text("取消") } },
            )
        }
        if (deleting in current.rows.indices) {
            val index = deleting
            AlertDialog(
                onDismissRequest = { deleting = -1 },
                title = { Text("删除语音") },
                text = { Text("确定删除“${current.rows[index]}”吗？") },
                confirmButton = {
                    TextButton(onClick = {
                        deleting = -1
                        request(current, P.DELETE, index)
                    }) { Text("删除") }
                },
                dismissButton = { TextButton(onClick = { deleting = -1 }) { Text("取消") } },
            )
        }
        if (groupDialog != 0) {
            val action = if (groupDialog == 1) P.ADD_GROUP else P.RENAME_GROUP
            AlertDialog(
                onDismissRequest = { groupDialog = 0 },
                title = { Text(if (groupDialog == 1) "添加分组" else "重命名分组") },
                text = {
                    OutlinedTextField(
                        value = groupName,
                        onValueChange = { if (it.length <= 255) groupName = it },
                        singleLine = true,
                        label = { Text("分组名") },
                    )
                },
                confirmButton = {
                    TextButton(enabled = groupName.isNotBlank(), onClick = {
                        groupDialog = 0
                        request(current, action, -1, groupName)
                    }) { Text("确定") }
                },
                dismissButton = { TextButton(onClick = { groupDialog = 0 }) { Text("取消") } },
            )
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