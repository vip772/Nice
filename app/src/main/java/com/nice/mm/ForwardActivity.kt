package com.nice.mm

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.os.ParcelFileDescriptor
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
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
import com.nice.mm.ui.theme.NiceTheme
import java.lang.ref.WeakReference

/** Ephemeral operation only: no contacts or selections enter saved state or settings. */
class ForwardActivity : ComponentActivity() {
    private data class Choice(val index: Int, val title: String, val subtitle: String, val group: Boolean, val avatar: String)
    private val main = Handler(Looper.getMainLooper())
    private val avatars = ForwardAvatarLoader()
    private val voice = ForwardVoicePlayer()
    private var voiceBusy by mutableStateOf(false)
    private var revision by mutableIntStateOf(0)
    private var contactPage by mutableStateOf(false)
    private val session = HostSession(this) { release() }
    private var remote: ResultReceiver? = null
    private var reply: ResultReceiver? = null
    private var dismiss: ResultReceiver? = null
    private var released = false
    private var completed = false
    private var failed = false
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
                if (page.released || page.completed || page.failed || !page.session.check()) return
                if (code != P.PAGE || data == null) { page.fail("转发页面已失效"); return }
                page.receive(data)
            }
        })
        dismiss = ReceiverTransport.remote(object : ResultReceiver(main) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                val audio = data?.getParcelable<ParcelFileDescriptor>("audio")
                val page = weak.get()
                if (page == null || page.released || page.completed || page.failed || !page.session.check()) {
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
        setContent { NiceTheme { ForwardSurface() } }
    }

    private fun fail(message: String) {
        failed = true; ready = false; status = message
        voiceBusy = false; voice.clear()
        choices.clear(); selected = emptySet()
        main.removeCallbacks(timeout)
    }

    private fun replace(next: Int) {
        if (next <= revision || released || completed) return
        revision = next
        voiceBusy = false; voice.clear()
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
        if (data.getInt("revision", -1) != revision) return
        val offset = data.getInt("offset", -1)
        val total = data.getInt("total", -1)
        val nextKind = data.getInt("kind", -1)
        val titles = data.getStringArrayList("titles") ?: run { fail("联系人数据无效"); return }
        val subtitles = data.getStringArrayList("subtitles") ?: run { fail("联系人数据无效"); return }
        val groups = data.getBooleanArray("groups") ?: run { fail("联系人数据无效"); return }
        val avatarUrls = data.getStringArrayList("avatars") ?: run { fail("联系人数据无效"); return }
        val count = titles.size
        if (offset != choices.size || offset < 0 || offset > total || total !in 0..ContactDirectoryProtocol.MAX_CONTACTS || nextKind !in 0..P.KIND_VOICE || nextKind == P.KIND_VOICE && total != 0 ||
            expected != -1 && total != expected || offset != 0 && nextKind != kind ||
            count !in 0..minOf(P.MAX_PAGE_ITEMS, total - offset) || count == 0 && offset < total ||
            count != subtitles.size || groups.size != count || avatarUrls.size != count ||
            titles.any { it.length > 256 } || subtitles.any { it.length > 512 } ||
            avatarUrls.any { it.length > ContactDirectoryProtocol.MAX_AVATAR_CHARS } ||
            P.PAGE_OVERHEAD_BYTES + titles.indices.sumOf { P.rowBytes(titles[it], subtitles[it], avatarUrls[it]) } > P.MAX_PAGE_BYTES) { fail("联系人数据无效"); return }
        if (offset == 0) {
            title = data.getString("title").orEmpty().take(256).ifBlank { "N转发" }
            summary = data.getString("summary").orEmpty().take(4096)
            confirm = data.getString("confirm").orEmpty().take(64).ifBlank { "确定" }
            kind = nextKind
            contactPage = data.getBoolean("contacts")
            expected = total
        }
        choices.addAll(titles.indices.map { Choice(offset + it, titles[it], subtitles[it], groups[it], avatarUrls[it]) })
        ready = true
        status = if (choices.size < total) "正在载入联系人 ${choices.size}/$total…" else ""
        if (choices.size < total) request(choices.size) else main.removeCallbacks(timeout)
    }

    private fun receiveVoice(data: Bundle?, audio: ParcelFileDescriptor?) {
        if (data == null || data.getInt("revision", -1) != revision || kind != P.KIND_VOICE || !ready) {
            runCatching { audio?.close() }; return
        }
        voiceBusy = data.getBoolean("busy")
        status = data.getString("status").orEmpty().take(256)
        if (audio != null) voice.load(audio, data.getInt("duration", 0))
    }

    private fun voiceAction(code: Int) {
        if (!ready || voiceBusy || released || failed || kind != P.KIND_VOICE || !session.check()) return
        voice.pause()
        voiceBusy = true
        status = if (code == P.VOICE_PREVIEW) "正在准备试听…" else "正在准备发送…"
        try { remote?.send(code, Bundle().apply { putInt("revision", revision) }) }
        catch (_: RuntimeException) { voiceBusy = false; status = "连接微信失败，请关闭后重试" }
    }

    private fun choose(indices: Set<Int>) {
        if (kind >= 3 || !ready || completed || !session.check() || indices.isEmpty() || indices.size > P.MAX_SELECTION) return
        completed = true
        try { remote?.send(P.SELECT, Bundle().apply {
            putInt("revision", revision); putIntegerArrayList("selected", ArrayList(indices.sorted()))
        }) }
        catch (_: RuntimeException) { completed = false; status = "提交失败，请关闭后重试"; return }
        finish()
    }

    @Composable
    private fun ForwardSurface() {
        var query by remember(revision) { mutableStateOf("") }
        var filter by remember(revision) { mutableIntStateOf(0) }
        val visible = remember(revision, choices.size, query, filter) {
            choices.filter { (filter == 0 || if (filter == 1) !it.group else it.group) &&
                (query.isBlank() || it.title.contains(query, true) || it.subtitle.contains(query, true)) }
        }
        BackHandler { finish() }
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { finish() }
                )
                .safeDrawingPadding().imePadding().padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(max = maxHeight)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(title, style = MaterialTheme.typography.headlineSmall)
                    if (summary.isNotEmpty()) Text(summary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodyMedium)
                    if (ready && kind == P.KIND_VOICE) {
                        FavoriteVoiceControls()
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
                        if (kind != 0) Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("已选 ${selected.size} 项 · 单次最多 ${P.MAX_SELECTION} 项", style = MaterialTheme.typography.bodySmall)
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
                        TextButton(onClick = { finish() }) { Text(if (kind == 3) "取消" else "返回") }
                        if (ready && kind in 1..2) {
                            Button(onClick = { choose(selected) }, enabled = selected.isNotEmpty()) { Text(confirm) }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun FavoriteVoiceControls() {
        var dragged by remember(revision) { mutableStateOf<Float?>(null) }
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalIconButton(onClick = { voice.toggle() }, enabled = voice.prepared && !voiceBusy) {
                        Icon(if (voice.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (voice.playing) "暂停" else "播放")
                    }
                    Text(if (voice.prepared) "试听" else if (voice.loaded) "正在加载试听…" else "点击预览后可试听",
                        Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text("${voiceTime(voice.position)} / ${voiceTime(voice.duration)}",
                        style = MaterialTheme.typography.labelMedium)
                }
                Slider(value = dragged ?: voice.position.toFloat(), onValueChange = { dragged = it },
                    valueRange = 0f..voice.duration.coerceAtLeast(1).toFloat(), enabled = voice.prepared && !voiceBusy,
                    onValueChangeFinished = { dragged?.let { voice.seekTo(it.toInt()) }; dragged = null })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton(onClick = { voice.seekTo(voice.position - 5000) }, enabled = voice.prepared && !voiceBusy) { Text("−5秒") }
                    TextButton(onClick = { voice.seekTo(voice.position + 5000) }, enabled = voice.prepared && !voiceBusy) { Text("+5秒") }
                }
            }
        }
        if (voice.error.isNotEmpty()) Text(voice.error, color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { finish() }, modifier = Modifier.weight(1f)) { Text("取消") }
            FilledTonalButton(onClick = { voiceAction(P.VOICE_PREVIEW) }, enabled = !voiceBusy,
                modifier = Modifier.weight(1f)) { Text(if (voice.loaded) "重载" else "预览") }
            Button(onClick = { voiceAction(P.VOICE_SEND) }, enabled = !voiceBusy,
                modifier = Modifier.weight(1f)) { Text("发送") }
        }
    }

    private fun voiceTime(millis: Int): String {
        val seconds = millis.coerceAtLeast(0) / 1000
        return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
    }

    @Composable
    private fun ChoiceCard(choice: Choice) {
        val checked = choice.index in selected
        Surface(
            onClick = {
                when {
                    kind == 0 -> choose(setOf(choice.index))
                    checked -> selected = selected - choice.index
                    selected.size < P.MAX_SELECTION -> selected = selected + choice.index
                    else -> status = "单次最多选择 ${P.MAX_SELECTION} 项"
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
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        var image by remember(revision, choice.index, choice.avatar) { mutableStateOf<android.graphics.Bitmap?>(null) }
        DisposableEffect(revision, choice.index, choice.avatar) {
            val cancel = avatars.load(choice.avatar) { image = it }
            onDispose { cancel() }
        }
        Box(Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center) {
            val bitmap = image
            if (bitmap != null) Image(bitmap.asImageBitmap(), contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text(if (choice.group) "群" else choice.title.take(1), color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }

    private fun release() {
        if (released) return
        released = true
        if (!completed) try { remote?.send(P.DISMISS, Bundle().apply { putInt("revision", revision) }) } catch (_: RuntimeException) { }
        remote = null; reply = null; dismiss = null
        choices.clear(); selected = emptySet()
        main.removeCallbacksAndMessages(null)
        avatars.close()
        voice.close()
    }
    override fun onResume() { super.onResume(); if (session.check()) voice.visible(true) }
    override fun onPause() { voice.visible(false); super.onPause() }
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean =
        if (session.check()) super.dispatchTouchEvent(event) else true
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        if (session.check()) super.dispatchKeyEvent(event) else true
    override fun onDestroy() { release(); session.close(); super.onDestroy() }
}