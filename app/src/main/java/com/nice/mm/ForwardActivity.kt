package com.nice.mm

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.runtime.config.ReceiverTransport
import com.nice.mm.ui.theme.NiceTheme
import java.lang.ref.WeakReference

/** Ephemeral operation only: no contacts or selections enter saved state or settings. */
class ForwardActivity : ComponentActivity() {
    private data class Choice(val index: Int, val title: String, val subtitle: String, val group: Boolean)
    private val main = Handler(Looper.getMainLooper())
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
    private var choices by mutableStateOf<List<Choice>>(emptyList())
    private var selected by mutableStateOf<Set<Int>>(emptySet())
    private var expected = -1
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
                if (code != 1 || data == null) { page.fail("转发页面已失效"); return }
                page.receive(data)
            }
        })
        dismiss = ReceiverTransport.remote(object : ResultReceiver(main) {
            override fun onReceiveResult(code: Int, data: Bundle?) { weak.get()?.finish() }
        })
        request(0)
        setContent { NiceTheme { ForwardSurface() } }
    }

    private fun fail(message: String) {
        failed = true; ready = false; status = message
        choices = emptyList(); selected = emptySet()
        main.removeCallbacks(timeout)
    }

    private fun request(offset: Int) {
        main.removeCallbacks(timeout)
        try {
            remote?.send(1, Bundle().apply {
                putInt("offset", offset); putParcelable("reply", reply); putParcelable("dismiss", dismiss)
            })
            main.postDelayed(timeout, 10_000)
        } catch (_: RuntimeException) { fail("连接微信失败") }
    }

    private fun receive(data: Bundle) {
        val offset = data.getInt("offset", -1)
        val total = data.getInt("total", -1)
        val nextKind = data.getInt("kind", -1)
        val titles = data.getStringArrayList("titles") ?: run { fail("联系人数据无效"); return }
        val subtitles = data.getStringArrayList("subtitles") ?: run { fail("联系人数据无效"); return }
        val groups = data.getBooleanArray("groups") ?: run { fail("联系人数据无效"); return }
        if (ready || offset != choices.size || offset < 0 || offset > total || offset % 64 != 0 || total !in 0..4096 || nextKind !in 0..3 ||
            expected != -1 && total != expected || offset != 0 && nextKind != kind ||
            titles.size != minOf(64, total - offset) || titles.size != subtitles.size || groups.size != titles.size ||
            titles.any { it.length > 256 } || subtitles.any { it.length > 512 }) { fail("联系人数据无效"); return }
        if (offset == 0) {
            title = data.getString("title").orEmpty().take(256).ifBlank { "N转发" }
            summary = data.getString("summary").orEmpty().take(4096)
            confirm = data.getString("confirm").orEmpty().take(64).ifBlank { "确定" }
            kind = nextKind
            expected = total
        }
        choices = choices + titles.indices.map { Choice(offset + it, titles[it], subtitles[it], groups[it]) }
        if (choices.size < total) { request(choices.size); return }
        main.removeCallbacks(timeout)
        ready = true
        status = ""
    }

    private fun choose(indices: Set<Int>) {
        if (!ready || completed || !session.check() || indices.isEmpty() || indices.size > 256) return
        completed = true
        try { remote?.send(2, Bundle().apply { putIntegerArrayList("selected", ArrayList(indices.sorted())) }) }
        catch (_: RuntimeException) { completed = false; status = "提交失败，请关闭后重试"; return }
        finish()
    }

    @Composable
    private fun ForwardSurface() {
        var query by remember { mutableStateOf("") }
        var filter by remember { mutableIntStateOf(0) }
        val visible = remember(choices, query, filter) {
            choices.filter { (filter == 0 || if (filter == 1) !it.group else it.group) &&
                (query.isBlank() || it.title.contains(query, true) || it.subtitle.contains(query, true)) }
        }
        BackHandler { finish() }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                if (summary.isNotEmpty()) Text(summary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodyMedium)
                if (!ready || kind == 3) {
                    if (!failed) CircularProgressIndicator()
                    Spacer(Modifier.weight(1f))
                } else {
                    if (kind != 0 || choices.size > 12) {
                        OutlinedTextField(query, { query = it.take(128) }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(), label = { Text("搜索") })
                    }
                    if (kind == 2) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("全部", "好友", "群聊").forEachIndexed { index, label ->
                            FilterChip(selected = filter == index, onClick = { filter = index }, label = { Text(label) })
                        }
                    }
                    if (kind != 0) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("已选择 ${selected.size}/256", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { selected = emptySet() }) { Text("清空") }
                    }
                    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                        items(visible, key = { it.index }) { choice ->
                            ListItem(headlineContent = { Text(choice.title) },
                                supportingContent = { if (choice.subtitle.isNotBlank()) Text(choice.subtitle) },
                                trailingContent = { if (kind != 0) Checkbox(selected.contains(choice.index), onCheckedChange = null) },
                                modifier = Modifier.clickable {
                                    if (kind == 0) choose(setOf(choice.index))
                                    else if (choice.index in selected) selected = selected - choice.index
                                    else if (selected.size < 256) selected = selected + choice.index
                                    else status = "每次最多选择 256 项"
                                })
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { finish() }) { Text(if (kind == 3) "取消" else "返回") }
                    if (ready && kind in 1..2) Button(onClick = { choose(selected) }, enabled = selected.isNotEmpty()) { Text(confirm) }
                }
            }
        }
    }

    private fun release() {
        if (released) return
        released = true
        if (!completed) try { remote?.send(0, null) } catch (_: RuntimeException) { }
        remote = null; reply = null; dismiss = null
        choices = emptyList(); selected = emptySet()
        main.removeCallbacksAndMessages(null)
    }
    override fun onResume() { super.onResume(); session.check() }
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean =
        if (session.check()) super.dispatchTouchEvent(event) else true
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        if (session.check()) super.dispatchKeyEvent(event) else true
    override fun onDestroy() { release(); session.close(); super.onDestroy() }
}