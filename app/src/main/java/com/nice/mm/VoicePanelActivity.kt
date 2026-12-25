package com.nice.mm

import com.nice.mm.ui.DialogPurpose
import com.nice.mm.ui.NiceAlertDialog
import com.nice.mm.ui.NiceDialogButton
import com.nice.mm.ui.NiceDialogSurface
import com.nice.mm.ui.NiceDropdownMenu
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nice.mm.core.feature.VoiceHiFi
import com.nice.mm.runtime.config.ConfigStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
        val deletable: Boolean,
        val songs: List<Song>,
        val hifi: Boolean,
    )

    private data class Playback(val index: Int = -1, val state: Int = P.IDLE, val rates: String = "")
    private var tuning by mutableStateOf<PanelTuning?>(null)
    private var playback by mutableStateOf(Playback())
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
                else if (code == P.PLAYBACK && data != null) activity.updatePlayback(data)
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
                putBoolean(P.CONTROLS, true)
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
        playback = Playback()
        page = Page(
            revision = revision,
            pick = pick,
            groups = groups,
            group = group,
            rows = rows,
            playlist = playlist,
            query = query,
            renameable = data.getBoolean(P.RENAMEABLE),
            deletable = group > 1 && data.getBoolean(P.DELETABLE),
            songs = songs,
            hifi = data.getBoolean(P.HIFI),
        )
        pending = false
        data.getString(P.NOTE)?.takeIf { it.isNotBlank() }?.let {
            Toast.makeText(this, it, Toast.LENGTH_SHORT).show()
        }
    }

    private fun updatePlayback(data: Bundle) {
        val current = page ?: return
        if (current.pick || !session.check()) return
        val revision = data.getInt(P.REVISION)
        if (revision < current.revision || pending && revision == current.revision) return
        val index = data.getInt(P.INDEX, -1)
        val state = data.getInt(P.STATE, -1)
        val count = if (current.playlist) current.songs.size else current.rows.size
        if (state !in P.IDLE..P.PAUSED || (if (state == P.IDLE) index != -1 else index !in 0 until count))
            return close(true)
        if (revision > current.revision) {
            if (!pending || revision != current.revision + 1) return close(true)
            main.removeCallbacks(timeout)
            page = current.copy(revision = revision)
            pending = false
        }
        playback = Playback(index, state, data.getString(P.RATES).orEmpty().take(128))
    }

    private fun request(current: Page, action: Int, index: Int, name: String? = null,
                        query: String? = null, tone: VoiceHiFi? = null) {
        if (ended || pending || page !== current || !session.check()) return
        pending = true
        if (action != P.TOGGLE_AUDIO) playback = Playback()
        main.postDelayed(timeout, 60_000)
        receiver?.send(action, Bundle().apply {
            putInt(P.REVISION, current.revision)
            putInt(P.INDEX, index)
            name?.let { putString(P.NAME, it) }
            query?.let { putString(P.QUERY, it) }
            if (action == P.COMPARE) putString(P.TONE, checkNotNull(tone).encode())
            if (current.hifi && (action == P.SEND || action == P.SEND_SONG))
                tuning?.let { putString(P.TONE, it.sendValue(current.playlist)) }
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
        var tuningOpen by remember(current.group, current.playlist) { mutableStateOf(false) }
        var retryLoad by remember { mutableIntStateOf(0) }
        LaunchedEffect(current.hifi, retryLoad) {
            if (!current.hifi) return@LaunchedEffect
            try {
                tuning = withContext(Dispatchers.IO) {
                    val values = ConfigStore(applicationContext).read()
                    PanelTuning(values[S.HIFI.id()] == true,
                        checkNotNull(VoiceHiFi.parse(values[S.LOCAL_TONE.id()] as? String ?: "0")),
                        checkNotNull(VoiceHiFi.parse(values[S.MUSIC_TONE.id()] as? String ?: "2")))
                }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { Toast.makeText(this@VoicePanelActivity, "音质设置读取失败，请点 HiFi 重试", Toast.LENGTH_SHORT).show() }
        }
        if (tuningOpen) tuning?.let { saved ->
            val names = remember(current.songs, current.rows) {
                if (current.playlist) current.songs.map { "${it.title} · ${it.artist}" } else current.rows
            }
            HiFiDialog(saved, current.playlist, names, playback.index, pending, playback.state != P.IDLE, playback.rates,
                compare = { index, recipe -> request(current, P.COMPARE, index, tone = recipe) },
                stop = { request(current, P.STOP_COMPARE, -1) },
                abort = { close(true) },
                finish = { next ->
                    if (next != null) tuning = next
                    tuningOpen = false
                })
        }
        val groupScroll = rememberLazyListState()
        LaunchedEffect(current.group, current.groups) {
            val index = current.group - 1
            if (index >= 0 && groupScroll.layoutInfo.visibleItemsInfo.none { it.index == index })
                groupScroll.scrollToItem(index)
        }

        fun openGroupDialog(kind: Int) {
            menuExpanded = false
            groupName = if (kind == P.RENAME_GROUP && current.group > 0) current.groups[current.group].removeSuffix("/") else ""
            groupDialog = kind
        }

        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.BottomCenter) {
            Box(
                Modifier.matchParentSize().clickable(
                    remember { MutableInteractionSource() }, indication = null,
                ) { close(true) },
            )
            NiceDialogSurface(
                Modifier.padding(12.dp).widthIn(max = 560.dp).fillMaxWidth()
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
                        HiFiChip(tuning?.enabled == true, !pending) {
                            focus.clearFocus()
                            when {
                                !current.hifi -> Toast.makeText(this@VoicePanelActivity, VOICE_HOST_RESTART_HINT, Toast.LENGTH_LONG).show()
                                tuning == null -> retryLoad++
                                else -> tuningOpen = true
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
                            NiceDropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("添加分组") },
                                    onClick = { openGroupDialog(P.ADD_GROUP) },
                                )
                                DropdownMenuItem(
                                    text = { Text("重命名分组") },
                                    enabled = current.renameable && !pending,
                                    onClick = { openGroupDialog(P.RENAME_GROUP) },
                                )
                                if (current.deletable) DropdownMenuItem(
                                    text = { Text("删除分组", color = MaterialTheme.colorScheme.error) },
                                    enabled = !pending,
                                    onClick = { openGroupDialog(P.DELETE_GROUP) },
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
                        SearchBar(query, { if (it.length <= 255) query = it }, submitSearch)
                    }
                    if (pending) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (!tuningOpen && playback.state != P.IDLE && playback.rates.isNotEmpty()) {
                        Text(playback.rates, Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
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
                                    AudioActions(current, index)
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
                                IconButton(
                                    enabled = !pending,
                                    onClick = { deleting = index },
                                    colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                ) { Icon(VoiceIcons.Delete, contentDescription = "删除") }
                                AudioActions(current, index)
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
            NiceAlertDialog(
                purpose = DialogPurpose.Edit,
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
                    NiceDialogButton(enabled = name.isNotBlank(), onClick = {
                        editing = -1
                        request(current, P.RENAME, index, name)
                    }) { Text("确定") }
                },
                dismissButton = { NiceDialogButton(secondary = true, onClick = { editing = -1 }) { Text("取消") } },
            )
        }
        if (deleting in current.rows.indices) {
            val index = deleting
            NiceAlertDialog(
                purpose = DialogPurpose.Destructive,
                onDismissRequest = { deleting = -1 },
                title = { Text("删除语音") },
                text = { Text("确定删除“${current.rows[index]}”吗？") },
                confirmButton = {
                    NiceDialogButton(danger = true, onClick = {
                        deleting = -1
                        request(current, P.DELETE, index)
                    }) { Text("删除") }
                },
                dismissButton = { NiceDialogButton(secondary = true, onClick = { deleting = -1 }) { Text("取消") } },
            )
        }
        if (groupDialog == P.DELETE_GROUP && current.deletable) {
            NiceAlertDialog(
                purpose = DialogPurpose.Destructive,
                onDismissRequest = { groupDialog = 0 },
                title = { Text("删除分组") },
                text = {
                    Text("确定删除“${current.groups[current.group]}”吗？组内 ${current.rows.size} 条语音将移入“${current.groups[1]}”。")
                },
                confirmButton = {
                    NiceDialogButton(danger = true, onClick = {
                        groupDialog = 0
                        request(current, P.DELETE_GROUP, -1)
                    }) { Text("删除分组") }
                },
                dismissButton = { NiceDialogButton(secondary = true, onClick = { groupDialog = 0 }) { Text("取消") } },
            )
        } else if (groupDialog == P.ADD_GROUP || groupDialog == P.RENAME_GROUP) {
            val action = groupDialog
            NiceAlertDialog(
                purpose = DialogPurpose.Edit,
                onDismissRequest = { groupDialog = 0 },
                title = { Text(if (action == P.ADD_GROUP) "添加分组" else "重命名分组") },
                text = {
                    OutlinedTextField(
                        value = groupName,
                        onValueChange = { if (it.length <= 255) groupName = it },
                        singleLine = true,
                        label = { Text("分组名") },
                    )
                },
                confirmButton = {
                    NiceDialogButton(enabled = groupName.isNotBlank(), onClick = {
                        groupDialog = 0
                        request(current, action, -1, groupName)
                    }) { Text("确定") }
                },
                dismissButton = { NiceDialogButton(secondary = true, onClick = { groupDialog = 0 }) { Text("取消") } },
            )
        }
    }

    @Composable
    private fun SearchBar(query: String, onChange: (String) -> Unit, submit: () -> Unit) {
        var focused by remember { mutableStateOf(false) }
        val colors = MaterialTheme.colorScheme
        val label = MaterialTheme.typography.labelLarge
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = query,
                onValueChange = onChange,
                enabled = !pending,
                modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = "搜索 QQ 音乐" },
                singleLine = true,
                textStyle = label.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
                decorationBox = { field ->
                    // Match the visible FilterChip while keeping the full row touchable.
                    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = FilterChipDefaults.Height)
                                .border(1.dp, if (focused) colors.primary else colors.outline, FilterChipDefaults.shape)
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (query.isEmpty()) Text(
                                "搜索 QQ 音乐", style = label, color = colors.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            field()
                        }
                    }
                },
            )
            AssistChip(enabled = !pending, onClick = submit, label = { Text("搜索") })
        }
    }

    @Composable
    private fun AudioActions(current: Page, index: Int) {
        val state = if (playback.index == index) playback.state else P.IDLE
        val playing = state == P.PLAYING
        val colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary)
        IconButton(
            enabled = !pending && state != P.PREPARING,
            colors = colors,
            onClick = { request(current, if (state == P.IDLE) P.PREVIEW_AUDIO else P.TOGGLE_AUDIO, index) },
        ) {
            val label = when (state) {
                P.PLAYING -> "暂停"
                P.PAUSED -> "继续播放"
                P.PREPARING -> "正在准备试听"
                else -> "播放"
            }
            Icon(if (playing) VoiceIcons.Pause else VoiceIcons.Play, contentDescription = label)
        }
        IconButton(
            enabled = !pending,
            colors = colors,
            onClick = { request(current, if (current.playlist) P.SEND_SONG else P.SEND, index) },
        ) { Icon(VoiceIcons.Send, contentDescription = "发送") }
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

private object VoiceIcons {
    private fun vector(name: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    private val ink = SolidColor(Color.Black)

    val Delete = vector("Delete").apply {
        path(stroke = ink, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(3.5f, 6f)
            lineTo(20.5f, 6f)
            moveTo(9f, 6f)
            lineTo(9f, 3f)
            lineTo(15f, 3f)
            lineTo(15f, 6f)
            moveTo(5.5f, 6f)
            lineTo(6.5f, 19f)
            quadTo(6.6f, 21f, 8.5f, 21f)
            lineTo(15.5f, 21f)
            quadTo(17.4f, 21f, 17.5f, 19f)
            lineTo(18.5f, 6f)
            moveTo(10f, 10f)
            lineTo(10f, 17f)
            moveTo(14f, 10f)
            lineTo(14f, 17f)
        }
    }.build()

    val Play = vector("Play").apply {
        path(fill = ink) {
            moveTo(6.5f, 4.8f)
            quadTo(6.5f, 3.1f, 8f, 4f)
            lineTo(20f, 11.1f)
            quadTo(21.5f, 12f, 20f, 12.9f)
            lineTo(8f, 20f)
            quadTo(6.5f, 20.9f, 6.5f, 19.2f)
            close()
        }
    }.build()

    val Pause = vector("Pause").apply {
        path(stroke = ink, strokeLineWidth = 4f, strokeLineCap = StrokeCap.Round) {
            moveTo(8f, 6f)
            lineTo(8f, 18f)
            moveTo(16f, 6f)
            lineTo(16f, 18f)
        }
    }.build()

    val Send = vector("Send").apply {
        path(stroke = ink, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(3f, 10.5f)
            lineTo(21f, 3f)
            lineTo(14f, 21f)
            lineTo(10.5f, 13.5f)
            close()
            moveTo(10.5f, 13.5f)
            lineTo(21f, 3f)
        }
    }.build()
}
