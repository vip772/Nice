package com.nice.mm

import com.nice.mm.ui.NiceDialogButton
import com.nice.mm.ui.NiceDialogSurface
import com.nice.mm.ui.NiceDropdownMenu
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nice.mm.runtime.config.ContactDirectoryProtocol
import com.nice.mm.runtime.config.ForwardPickerProtocol as P
import com.nice.mm.runtime.config.ReceiverTransport
import com.nice.mm.runtime.config.VoicePlaybackInfo
import com.nice.mm.ui.theme.NiceTheme
import com.nice.mm.ui.choice.CapsuleChoiceOverlay
import com.nice.mm.ui.choice.CapsuleChoices
import com.nice.mm.runtime.host.monet.MonetUiTheme
import java.lang.ref.WeakReference

/** Ephemeral operation only: no contacts or selections enter saved state or settings. */
class ForwardActivity : ComponentActivity() {
    private data class Choice(val index: Int, val title: String, val subtitle: String, val group: Boolean, val avatar: String,
        val aliases: List<String> = emptyList(), val labels: List<String> = emptyList(), val folders: List<String> = emptyList(), val backupAvatar: String = "")
    private data class Selection(val revision: Int, val indices: List<Int>)
    private val main = Handler(Looper.getMainLooper())
    private val avatars = ForwardAvatarLoader()
    private val voice = ForwardVoicePlayer()
    private val playbackOptions by lazy(LazyThreadSafetyMode.NONE) { VoicePlaybackOptions() }
    private var waveformRequest: VoiceWaveform.Request? = null
    private var waveformPeaks by mutableStateOf<FloatArray?>(null)
    private var waveformUnavailable by mutableStateOf(false)
    private var voiceBusy by mutableStateOf(false)
    private var capsuleOnly by mutableStateOf(false)
    private var voicePreviewOnly by mutableStateOf(false)
    private var canFloat = false
    private var handedOff = false
    private var voiceInfo by mutableStateOf<VoicePlaybackInfo?>(null)
    private var playbackActions by mutableStateOf(false)
    private var savedVoicePath by mutableStateOf("")
    private val playbackWindow by lazy(LazyThreadSafetyMode.NONE) { intent.getBooleanExtra(P.EXTRA_PLAYBACK_WINDOW, false) }
    private var revision by mutableIntStateOf(0)
    private var contactPage by mutableStateOf(false)
    private val session = HostSession(this) { release() }
    private var remote: ResultReceiver? = null
    private var reply: ResultReceiver? = null
    private var dismiss: ResultReceiver? = null
    private var released = false
    private var pendingSelection by mutableStateOf<Selection?>(null)
    private var switchingPage by mutableStateOf(false)
    private var editSpec by mutableStateOf<ForwardEditSpec?>(null)
    private var pendingEdit by mutableStateOf<Bundle?>(null)
    private var allowEmpty by mutableStateOf(false)
    private var maxSelection by mutableIntStateOf(P.MAX_SELECTION)
    private var failed by mutableStateOf(false)
    private var title by mutableStateOf("N转发")
    private var summary by mutableStateOf("")
    private var confirm by mutableStateOf("确定")
    private var kind by mutableIntStateOf(3)
    private var ready by mutableStateOf(false)
    private var status by mutableStateOf("正在连接微信…")
    private val choices = mutableStateListOf<Choice>()
    private var selected by mutableStateOf<Set<Int>>(emptySet())
    private var expected by mutableIntStateOf(-1)
    private val timeout = Runnable { fail("连接已超时，请关闭后重试") }

    @Suppress("DEPRECATION")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (!session.attach(intent)) return
        remote = intent.getParcelableExtra("forward")
        if (remote == null) { finish(); return }
        val weak = WeakReference(this)
        reply = ReceiverTransport.remote(object : ResultReceiver(main) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                val page = weak.get() ?: return
                if (page.handedOff || page.released || page.failed || !page.session.check()) return
                if (code != P.PAGE || data == null) { page.fail("转发页面已失效"); return }
                page.receive(data)
            }
        })
        dismiss = ReceiverTransport.remote(object : ResultReceiver(main) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                val audio = data?.getParcelable<ParcelFileDescriptor>("audio")
                val page = weak.get()
                if (page == null || page.handedOff || page.released || page.failed || !page.session.check()) {
                    runCatching { audio?.close() }; return
                }
                if (code == P.VOICE_STATE) { page.receiveVoice(data, audio); return }
                runCatching { audio?.close() }
                if (code == P.REPLACE && data != null) page.replace(data.getInt("revision", -1))
                else if (code == P.DISMISS) page.finish()
            }
        })
        window.setBackgroundDrawableResource(android.R.color.transparent)
        enableEdgeToEdge()
        request(0)
        val theme = MonetUiTheme.fromIntent(intent)
        setContent { NiceTheme(theme) { ForwardSurface() } }
    }

    private fun fail(message: String) {
        failed = true; ready = false; status = message
        pendingEdit = null; editSpec = null
        pendingSelection = null; switchingPage = false
        voiceBusy = false; playbackActions = false; savedVoicePath = ""; voiceInfo = null; voice.clear()
        clearWaveform()
        choices.clear(); selected = emptySet()
        main.removeCallbacks(timeout)
    }

    private fun replace(next: Int) {
        if (next <= revision || released) return
        revision = next
        pendingEdit = null; editSpec = null
        pendingSelection = null; switchingPage = true
        voiceBusy = false; playbackActions = false; savedVoicePath = ""; voiceInfo = null; voice.clear()
        clearWaveform()
        choices.clear(); selected = emptySet(); expected = -1
        ready = false; failed = false; status = "正在载入…"
        request(0)
    }

    private fun request(offset: Int) {
        main.removeCallbacks(timeout)
        try {
            remote?.send(P.PAGE, Bundle().apply {
                putInt("revision", revision); putInt("offset", offset)
                putParcelable("reply", reply); putParcelable("dismiss", dismiss)
            })
            main.postDelayed(timeout, 10_000)
        } catch (_: RuntimeException) { fail("连接微信失败") }
    }

    private fun receive(data: Bundle) {
        if (data.getInt("revision", -1) != revision || pendingSelection != null || pendingEdit != null) return
        val offset = data.getInt("offset", -1)
        val total = data.getInt("total", -1)
        val nextKind = data.getInt("kind", -1)
        if (nextKind in ForwardEditSpec.TEXT..ForwardEditSpec.DATETIME) {
            if (offset != 0 || total != 0 || expected != -1) { fail("编辑页面数据无效"); return }
            val spec = ForwardEditSpec.read(nextKind, data) ?: run { fail("编辑参数无效"); return }
            title = data.getString("title").orEmpty().take(256).ifBlank { "编辑" }
            summary = data.getString("summary").orEmpty().take(4096)
            confirm = data.getString("confirm").orEmpty().take(64).ifBlank { "确定" }
            kind = nextKind; expected = 0; editSpec = spec
            ready = true; switchingPage = false; status = ""
            main.removeCallbacks(timeout)
            return
        }
        val titles = data.getStringArrayList("titles") ?: run { fail("联系人数据无效"); return }
        val subtitles = data.getStringArrayList("subtitles") ?: run { fail("联系人数据无效"); return }
        val groups = data.getBooleanArray("groups") ?: run { fail("联系人数据无效"); return }
        val avatarUrls = data.getStringArrayList("avatars") ?: run { fail("联系人数据无效"); return }
        val metadata = data.getStringArrayList("contactMetadata")
        val count = titles.size
        if (offset != choices.size || offset < 0 || offset > total || total !in 0..ContactDirectoryProtocol.MAX_CONTACTS || nextKind !in 0..P.KIND_VOICE || nextKind == P.KIND_VOICE && total != 0 ||
            expected != -1 && total != expected || offset != 0 && nextKind != kind ||
            count !in 0..minOf(P.MAX_PAGE_ITEMS, total - offset) || count == 0 && offset < total ||
            count != subtitles.size || groups.size != count || avatarUrls.size != count ||
            metadata != null && (metadata.size != count || metadata.any { it.length > 40 * 1024 }) ||
            titles.any { it.length > 256 } || subtitles.any { it.length > 512 } ||
            avatarUrls.any { it.length > ContactDirectoryProtocol.MAX_AVATAR_CHARS } ||
            P.PAGE_OVERHEAD_BYTES + titles.indices.sumOf { P.rowBytes(titles[it], subtitles[it], avatarUrls[it]) + (metadata?.get(it)?.length ?: 0) * 2 + 16 } > P.MAX_PAGE_BYTES) { fail("联系人数据无效"); return }
        if (offset == 0) {
            title = data.getString("title").orEmpty().take(256).ifBlank { "N转发" }
            summary = data.getString("summary").orEmpty().take(4096)
            confirm = data.getString("confirm").orEmpty().take(64).ifBlank { "确定" }
            kind = nextKind
            contactPage = data.getBoolean("contacts")
            val extra = data.getBundle("extra") ?: data
            capsuleOnly = kind == 0 && extra.getBoolean("capsuleOnly", false)
            if (capsuleOnly && total !in 1..6) { fail("选择参数无效"); return }
            voicePreviewOnly = kind == P.KIND_VOICE && extra.getBoolean("previewOnly", false)
            playbackActions = voicePreviewOnly && extra.getBoolean("playbackActions", false)
            canFloat = voicePreviewOnly && extra.getBoolean(P.FLOAT_CONTROL, false)
            allowEmpty = extra.getBoolean("allowEmpty", false)
            maxSelection = extra.getInt("maxSelection", P.MAX_SELECTION).coerceAtMost(total)
            val initial = extra.getIntegerArrayList("initialSelected")
                ?: extra.getIntArray("initialSelected")?.toCollection(ArrayList()) ?: arrayListOf()
            if (maxSelection < 0 || initial.any { it !in 0 until total } ||
                initial.toSet().size != initial.size || initial.size > maxSelection) {
                fail("选择参数无效"); return
            }
            selected = initial.toSet()
            expected = total
        }
        val incoming = try {
            titles.indices.map { index ->
                val extra = metadata?.get(index)?.let { org.json.JSONObject(it) }
                fun entries(key: String, max: Int, length: Int): List<String> {
                    val values = extra?.optJSONArray(key) ?: return emptyList()
                    require(values.length() <= max)
                    return (0 until values.length()).map { values.getString(it).also { value -> require(value.length <= length) } }
                }
                val backup = extra?.optString("backupAvatar").orEmpty()
                require(backup.length <= ContactDirectoryProtocol.MAX_AVATAR_CHARS &&
                    (backup.isEmpty() || backup.startsWith("https://")))
                Choice(offset + index, titles[index], subtitles[index], groups[index], avatarUrls[index],
                    entries("aliases", 3, 256), entries("labels", 32, 128), entries("groups", 5, 20), backup)
            }
        } catch (_: Exception) { fail("联系人数据无效"); return }
        choices.addAll(incoming)
        ready = true
        switchingPage = false
        status = if (choices.size < total) "正在载入联系人 ${choices.size}/$total…" else ""
        if (choices.size < total) request(choices.size) else main.removeCallbacks(timeout)
        // Request only after PAGE arrived and this revision can receive VOICE_STATE.
        if (offset == 0 && voicePreviewOnly) {
            voiceAction(P.VOICE_PREVIEW)
            if (voiceBusy && voiceInfo == null) main.postDelayed(timeout, 10_000)
        }
    }

    private fun receiveVoice(data: Bundle?, audio: ParcelFileDescriptor?) {
        if (data == null || data.getInt("revision", -1) != revision || kind != P.KIND_VOICE || !ready) {
            runCatching { audio?.close() }; return
        }
        voiceBusy = data.getBoolean("busy")
        status = data.getString("status").orEmpty().take(256)
        if (voicePreviewOnly && data.containsKey("voiceInfo")) voiceInfo = VoicePlaybackInfo.read(data.getBundle("voiceInfo"))
        if (voicePreviewOnly && (!voiceBusy || voiceInfo != null)) main.removeCallbacks(timeout)
        if (playbackActions) savedVoicePath = data.getString("savedVoicePath").orEmpty().take(4096)
        if (audio != null) {
            val duration = data.getInt("duration", 0)
            clearWaveform()
            if (voicePreviewOnly) {
                waveformRequest = VoiceWaveform.request(audio, duration, main, ::completeWaveform)
                waveformUnavailable = waveformRequest == null
            }
            voice.load(audio, duration, autoPlay = !voicePreviewOnly)
        }
    }

    private fun clearWaveform() {
        waveformRequest?.close()
        waveformRequest = null
        waveformPeaks = null
        waveformUnavailable = false
    }

    private fun completeWaveform(request: VoiceWaveform.Request, peaks: FloatArray?) {
        if (waveformRequest !== request) return
        waveformRequest = null
        waveformPeaks = peaks
        waveformUnavailable = peaks == null
    }

    private fun voiceAction(code: Int) {
        if (!ready || voiceBusy || released || failed || kind != P.KIND_VOICE || !session.check()) return
        if ((code == P.SAVE_PLAYBACK || code == P.FORWARD_PLAYBACK) && (!playbackActions || !voice.prepared)) return
        voice.pause()
        voiceBusy = true
        savedVoicePath = ""
        status = when (code) {
            P.VOICE_PREVIEW -> "正在准备试听…"
            P.SAVE_PLAYBACK -> "正在保存 MP3…"
            P.FORWARD_PLAYBACK -> "正在载入转发对象…"
            else -> "正在准备发送…"
        }
        try { remote?.send(code, Bundle().apply { putInt("revision", revision) }) }
        catch (_: RuntimeException) { voiceBusy = false; status = "连接微信失败，请关闭后重试" }
    }

    private fun choose(indices: Set<Int>) {
        if (kind >= 3 || !ready || pendingSelection != null || released || failed || isFinishing || isDestroyed ||
            !session.check() || indices.isEmpty() && !allowEmpty || indices.size > maxSelection ||
            indices.any { index -> choices.none { it.index == index } }) return
        // Keep one window. Remove this card before dispatching a choice that may open another page.
        pendingSelection = Selection(revision, indices.sorted())
        switchingPage = true
        main.removeCallbacks(timeout)
    }

    private fun submitSelection(selection: Selection) {
        if (pendingSelection !== selection || revision != selection.revision || released || failed ||
            isFinishing || isDestroyed || !session.check()) return
        try {
            remote?.send(P.SELECT, Bundle().apply {
                putInt("revision", selection.revision)
                putIntegerArrayList("selected", ArrayList(selection.indices))
            })
            main.postDelayed(timeout, 10_000)
        } catch (_: RuntimeException) {
            fail("提交失败，请关闭后重试")
        }
    }

    private fun chooseEdit(value: Bundle) {
        if (!ready || editSpec == null || pendingEdit != null || released || failed || !session.check()) return
        value.putInt("revision", revision)
        pendingEdit = value
        switchingPage = true
        main.removeCallbacks(timeout)
    }

    private fun submitEdit(value: Bundle) {
        if (pendingEdit !== value || value.getInt("revision", -1) != revision || released || failed ||
            isFinishing || isDestroyed || !session.check()) return
        try {
            remote?.send(ForwardEditSpec.EDIT, value)
            main.postDelayed(timeout, 10_000)
        } catch (_: RuntimeException) { fail("提交失败，请关闭后重试") }
    }

    @Composable
    private fun PickerFilter(title: String, values: List<String>, selected: String, onSelected: (String) -> Unit) {
        var expanded by remember(revision) { mutableStateOf(false) }
        Box {
            TextButton(onClick = { expanded = true }) { Text("$title：${selected.ifEmpty { "全部" }}") }
            NiceDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                (listOf("") + values).forEach { value ->
                    DropdownMenuItem(text = { Text(value.ifEmpty { "全部" }) },
                        onClick = { expanded = false; onSelected(value) })
                }
            }
        }
    }
    @Composable
    private fun ForwardSurface() {
        val edit = pendingEdit
        LaunchedEffect(edit) {
            if (edit != null) { withFrameNanos { }; withFrameNanos { }; submitEdit(edit) }
        }
        val selection = pendingSelection
        LaunchedEffect(selection) {
            if (selection != null) {
                // The first frame applies the empty card tree; the next starts after it was drawn.
                // This is driven by this visible Nice window, never by the covered WeChat decor.
                withFrameNanos { }
                withFrameNanos { }
                submitSelection(selection)
            }
        }
        var query by remember(revision) { mutableStateOf("") }
        var filter by remember(revision) { mutableIntStateOf(0) }
        var label by remember(revision) { mutableStateOf("") }
        var folder by remember(revision) { mutableStateOf("") }
        val labels = remember(revision, choices.size) { choices.flatMap { it.labels }.distinct().sorted() }
        val folders = remember(revision, choices.size) { choices.flatMap { it.folders }.distinct().sorted() }
        val visible = remember(revision, choices.size, query, filter, label, folder) {
            choices.filter { (filter == 0 || if (filter == 1) !it.group else it.group) &&
                (label.isEmpty() || label in it.labels) && (folder.isEmpty() || folder in it.folders) &&
                (query.isBlank() || it.title.contains(query, true) || it.subtitle.contains(query, true) ||
                    it.aliases.any { name -> name.contains(query, true) } || it.labels.any { name -> name.contains(query, true) }) }
        }
        BackHandler { closeSurface() }
        if (capsuleOnly && ready) {
            if (!switchingPage) CapsuleChoiceOverlay(
                choices = CapsuleChoices.quickReplies(choices.map { it.title }),
                onSelect = { choose(setOf(it)) }, onDismiss = { finish() })
            return
        }
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { closeSurface() }
                )
                .safeDrawingPadding().imePadding().padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            // PAGE enables the handshake, not an empty player. An error still opens
            // the surface, and a source snapshot does not need a playable FD yet.
            val waitingForInfo = ready && voicePreviewOnly && voiceBusy && voiceInfo == null
            if (!switchingPage && !waitingForInfo && (!playbackWindow || ready || failed)) key(revision) {
                NiceDialogSurface(
                    modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(max = maxHeight)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                ) {
                    if (ready && kind == P.KIND_VOICE && voicePreviewOnly) {
                        VoicePlaybackPanel(voice, voiceInfo ?: VoicePlaybackInfo(), status, voiceBusy, playbackActions, savedVoicePath,
                            options = playbackOptions, waveformPeaks = waveformPeaks, waveformUnavailable = waveformUnavailable,
                            onSave = { voiceAction(P.SAVE_PLAYBACK) }, onForward = { voiceAction(P.FORWARD_PLAYBACK) })
                    } else Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(if (playbackWindow && revision == 0 && failed) "语音播放器" else title,
                            style = MaterialTheme.typography.headlineSmall)
                        if (summary.isNotEmpty()) Text(summary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodyMedium)
                        if (ready && kind == P.KIND_VOICE) {
                            ForwardVoiceControls(
                                player = voice,
                                busy = voiceBusy,
                                onPreview = { voiceAction(P.VOICE_PREVIEW) },
                                onSend = { voiceAction(P.VOICE_SEND) },
                                previewOnly = false,
                                onClose = ::finish
                            )
                        } else if (ready && editSpec != null) {
                            ForwardEditor(editSpec!!, confirm, ::chooseEdit)
                        } else if (!ready || kind == 3) {
                            if (!failed) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                        } else {
                            if (kind != 0 || choices.size > 12) {
                                BasicTextField(
                                    value = query,
                                    onValueChange = { query = it.take(128) },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                    decorationBox = { field ->
                                        Box(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                                            if (query.isEmpty()) Text("搜索", style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            field()
                                        }
                                    }
                                )
                            }
                            if (kind == 2) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("全部", "好友", "群聊").forEachIndexed { index, label ->
                                    FilterChip(selected = filter == index, onClick = { filter = index }, modifier = Modifier.weight(1f),
                                        label = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Text(label) } })
                                }
                            }
                            if (kind == 2 && labels.isNotEmpty()) {
                                PickerFilter("标签", labels, label) { label = it }
                            }
                            if (kind == 2 && folders.isNotEmpty()) {
                                PickerFilter("会话分组", folders, folder) { folder = it }
                            }
                            if (kind != 0) Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("已选 ${selected.size} 项 · 单次最多 $maxSelection 项", style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { selected = emptySet() }) { Text("清空") }
                            }
                            LazyColumn(
                                modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (visible.isEmpty()) item {
                                    Text("没有匹配的结果", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                items(visible, key = { it.index }) { choice ->
                                    ChoiceCard(choice)
                                }
                            }
                        }
                        if (kind != P.KIND_VOICE || !ready) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            NiceDialogButton(onClick = { finish() }, secondary = true) { Text(if (kind == 3) "取消" else "返回") }
                            if (ready && kind in 1..2) {
                                NiceDialogButton(onClick = { choose(selected) }, enabled = (allowEmpty || selected.isNotEmpty()) && selected.size <= maxSelection && selected.all { it < choices.size }) { Text(confirm) }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ChoiceCard(choice: Choice) {
        val checked = choice.index in selected
        Surface(
            onClick = {
                when {
                    kind == 0 -> choose(setOf(choice.index))
                    checked -> selected = selected - choice.index
                    selected.size < maxSelection -> selected = selected + choice.index
                    else -> status = "单次最多选择 $maxSelection 项"
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = if (checked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (contactPage) {
                    ContactAvatar(choice)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(choice.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (choice.subtitle.isNotBlank()) {
                        Text(
                            choice.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (checked) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (kind != 0) Checkbox(checked = checked, onCheckedChange = null)
            }
        }
    }

    @Composable
    private fun ContactAvatar(choice: Choice) {
        var image by remember(revision, choice.index, choice.avatar, choice.backupAvatar) { mutableStateOf<android.graphics.Bitmap?>(null) }
        DisposableEffect(revision, choice.index, choice.avatar, choice.backupAvatar) {
            var disposed = false
            var cancelBackup: (() -> Unit)? = null
            val primary = choice.avatar.ifBlank { choice.backupAvatar }
            val cancel = avatars.load(primary) { bitmap ->
                if (!disposed && bitmap == null && choice.backupAvatar.isNotBlank() && primary != choice.backupAvatar) {
                    cancelBackup = avatars.load(choice.backupAvatar) { if (!disposed) image = it }
                } else if (!disposed) image = bitmap
            }
            onDispose { disposed = true; cancel(); cancelBackup?.invoke() }
        }
        Box(Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center) {
            val bitmap = image
            if (bitmap != null) Image(bitmap.asImageBitmap(), contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text(if (choice.group) "群" else choice.title.take(1), color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }

    // Only user dismissal of a prepared preview can transfer playback. Host dismissal and
    // forwarding transitions keep the normal release path.
    private fun closeSurface() {
        if (isFinishing || released) return
        if (ready && voicePreviewOnly && kind == P.KIND_VOICE && !switchingPage && !failed) {
            val options = playbackOptions
            if (options.editing) { options.editing = false; return }
            if (options.saving) return
            val target = remote
            if (canFloat && target != null && options.ready && options.takeover && options.floating &&
                !voiceBusy && voice.prepared && session.check()) {
                handedOff = FloatingVoiceSession.transfer(voice, target, revision)
            }
        }
        finish()
    }

    private fun release() {
        if (released) return
        released = true
        pendingEdit = null; editSpec = null
        pendingSelection = null
        try { remote?.send(P.DISMISS, Bundle().apply { putInt("revision", revision) }) } catch (_: RuntimeException) { }
        remote = null; reply = null; dismiss = null
        choices.clear(); selected = emptySet()
        main.removeCallbacksAndMessages(null)
        avatars.close()
        clearWaveform()
        if (!handedOff) voice.close()
    }
    override fun onResume() { super.onResume(); if (!handedOff && session.check()) voice.visible(true) }
    override fun onPause() { if (!handedOff) voice.visible(false); super.onPause() }
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean =
        if (session.check()) super.dispatchTouchEvent(event) else true
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        if (session.check()) super.dispatchKeyEvent(event) else true
    override fun onDestroy() { release(); session.close(); super.onDestroy() }
}