package com.nice.mm

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.ResultReceiver
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.nice.mm.runtime.config.ReceiverTransport
import com.nice.mm.ui.theme.NiceTheme
import com.nice.mm.runtime.host.monet.MonetUiTheme
import java.lang.ref.WeakReference

/** Ephemeral host snapshot. Chat content never enters settings, saved state, logs or storage. */
class MessageDetailsActivity : ComponentActivity() {
    private val main = Handler(android.os.Looper.getMainLooper())
    private val session = HostSession(this) { releaseRemote() }
    private var remote: ResultReceiver? = null
    private var released = false
    private var title by mutableStateOf("消息详情")
    private var original = ""
    private var initial = ""
    private var mentions by mutableStateOf<List<String>>(emptyList())
    private var value by mutableStateOf(TextFieldValue())
    private var ready by mutableStateOf(false)
    private var sending by mutableStateOf(false)
    private var status by mutableStateOf("正在读取消息详情")
    private val rawChunks = arrayOfNulls<String>(32)
    private val displayChunks = arrayOfNulls<String>(32)
    private var chunkReply: ResultReceiver? = null
    private var readFailed = false
    private var sendGeneration = 0
    private var expected = 0
    private var received = 0
    private var rawSize = 0
    private var displaySize = 0
    private val timeout = Runnable {
        if (!ready) {
            readFailed = true; status = "消息详情读取失败，请关闭后重试"; clearChunks()
            try { remote?.send(0, null) } catch (_: RuntimeException) { }
        } else if (sending) { status = "未收到发送结果，请先检查聊天记录；本窗口已暂停重复发送" }
    }

    @Suppress("DEPRECATION")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (!session.attach(intent)) return
        remote = intent.getParcelableExtra("details")
        if (remote == null) { finish(); return }
        val page = WeakReference(this)
        val reply = object : ResultReceiver(main) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                val activity = page.get() ?: return
                if (activity.released || !activity.session.check() || activity.ready || activity.readFailed) return
                if (code != 1 || data == null) { activity.status = "消息详情已失效"; return }
                activity.receive(data)
            }
        }
        chunkReply = ReceiverTransport.remote(reply)
        val dismiss = object : ResultReceiver(main) {
            override fun onReceiveResult(code: Int, data: Bundle?) { page.get()?.finish() }
        }
        try {
            remote?.send(1, Bundle().apply {
                putParcelable("reply", chunkReply)
                putParcelable("dismiss", ReceiverTransport.remote(dismiss))
            })
            main.postDelayed(timeout, 10_000)
        } catch (_: RuntimeException) { status = "消息详情连接失败" }
        val theme = MonetUiTheme.fromIntent(intent)
        setContent { NiceTheme(theme) { DetailsSurface() } }
    }

    private fun receive(data: Bundle) {
        val count = data.getInt("count")
        val index = data.getInt("index", -1)
        val raw = data.getString("raw") ?: return
        val text = data.getString("initial") ?: return
        if (count !in 1..32 || index !in 0 until count || raw.length > 32768 || text.length > 32768 ||
            expected != 0 && count != expected || rawChunks[index] != null) return
        if (rawSize + raw.length > 512 * 1024 || displaySize + text.length > 1024 * 1024) return
        if (index == 0) {
            title = data.getString("title").orEmpty().take(256).ifBlank { "消息详情" }
            val targets = data.getStringArrayList("mentions").orEmpty()
            if (targets.size > 256 || targets.any { it.length > 512 }) return
            mentions = targets.toList()
        }
        expected = count
        rawChunks[index] = raw
        displayChunks[index] = text
        rawSize += raw.length
        displaySize += text.length
        received++
        if (received != expected) {
            val next = (0 until expected).first { rawChunks[it] == null }
            try { remote?.send(1, Bundle().apply { putInt("index", next); putParcelable("reply", chunkReply) }) }
            catch (_: RuntimeException) { readFailed = true; status = "消息详情连接失败"; clearChunks() }
            return
        }
        original = (0 until expected).joinToString("") { rawChunks[it].orEmpty() }
        initial = (0 until expected).joinToString("") { displayChunks[it].orEmpty() }
        value = TextFieldValue(initial)
        ready = true
        status = ""
        main.removeCallbacks(timeout)
        clearChunks()
    }

    private fun clearChunks() {
        rawChunks.fill(null); displayChunks.fill(null)
        expected = 0; received = 0; rawSize = 0; displaySize = 0
    }

    private fun payload() = if (value.text == initial) original else value.text.replace(Regex(">\\s+<"), "><")

    private fun copy(editing: Boolean) {
        if (!session.check() || !ready) return
        val start = value.selection.min.coerceIn(0, value.text.length)
        val end = value.selection.max.coerceIn(start, value.text.length)
        val selected = end > start
        val text = if (selected) value.text.substring(start, end) else if (editing) payload() else original
        (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
            ?.setPrimaryClip(ClipData.newPlainText("消息详情", text))
        if (selected) status = "已复制选中内容" else finish()
    }

    private fun send() {
        if (sending || !ready || !session.check()) return
        val text = payload().trim()
        val lower = text.lowercase(java.util.Locale.ROOT)
        status = when {
            text.isBlank() -> "发送失败：会话或内容为空"
            text.length > 32768 -> "发送内容不能超过 32768 个字符"
            lower.contains("<img") && !lower.contains("<appmsg") -> "图片 XML 不能直接发送，请下载后走图片发送"
            text.startsWith("<") && text.endsWith(">") && !(lower.contains("<appmsg") && lower.contains("</appmsg>")) -> "当前只支持 AppMsg 卡片 XML 发送"
            else -> ""
        }
        if (status.isNotEmpty()) return
        sending = true
        val ticket = ++sendGeneration
        val page = WeakReference(this)
        val reply = object : ResultReceiver(main) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                val activity = page.get() ?: return
                if (activity.released || !activity.session.check() || ticket != activity.sendGeneration) return
                activity.main.removeCallbacks(activity.timeout)
                activity.sending = false
                if (code == 1) activity.finish() else activity.status = "发送失败"
            }
        }
        try {
            remote?.send(2, Bundle().apply { putString("text", text); putParcelable("reply", ReceiverTransport.remote(reply)) })
            main.postDelayed(timeout, 15_000)
        } catch (_: RuntimeException) { sending = false; status = "发送失败" }
    }

    @Composable
    private fun DetailsSurface() {
        var editing by remember { mutableStateOf(false) }
        var search by remember { mutableStateOf(false) }
        var query by remember { mutableStateOf("") }
        var replacement by remember { mutableStateOf("") }
        var current by remember { mutableIntStateOf(-1) }
        val positions = remember(value.text, query) {
            if (query.isEmpty()) emptyList() else buildList {
                var offset = 0
                while (offset <= value.text.length) {
                    val index = value.text.indexOf(query, offset)
                    if (index < 0) break
                    add(index); offset = index + query.length
                }
            }
        }
        fun select(next: Boolean) {
            if (query.isEmpty()) { status = "请输入搜索内容"; return }
            if (positions.isEmpty()) { current = -1; status = "未找到: $query"; return }
            current = if (current < 0) { if (next) 0 else positions.lastIndex }
                else if (next) (current + 1) % positions.size else (current - 1 + positions.size) % positions.size
            val start = positions[current]
            value = value.copy(selection = TextRange(start, start + query.length))
            status = "${current + 1}/${positions.size}"
        }
        fun showSearch() {
            val selection = value.selection
            if (!selection.collapsed) query = value.text.substring(selection.min, selection.max)
            current = -1; search = !search
        }
        BackHandler { if (search) search = false else finish() }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                if (mentions.isNotEmpty()) {
                    Text("艾特对象", style = MaterialTheme.typography.labelLarge)
                    Text(mentions.joinToString("\n"), modifier = Modifier.heightIn(max = 120.dp).verticalScroll(rememberScrollState()),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (search) {
                    OutlinedTextField(query, { query = it; current = -1 }, label = { Text("搜索") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(replacement, { replacement = it }, label = { Text("替换为") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { select(false) }) { Text("上一个") }
                        TextButton(onClick = { select(true) }) { Text("下一个") }
                        TextButton(onClick = {
                            val start = value.selection.min
                            val end = value.selection.max
                            if (query.isEmpty()) status = "请输入搜索内容"
                            else if (value.text.substring(start, end) != query) select(true)
                            else {
                                val result = value.text.replaceRange(start, end, replacement)
                                if (result.length <= 1024 * 1024) {
                                    value = TextFieldValue(result, TextRange(start + replacement.length))
                                    current = -1; status = "已替换 1 处"
                                } else status = "替换后的内容超出容量"
                            }
                        }, enabled = !sending) { Text("替换") }
                    }
                    Row {
                        TextButton(onClick = {
                            if (query.isEmpty()) status = "请输入搜索内容"
                            else if (positions.isEmpty()) status = "未找到: $query"
                            else if (value.text.length.toLong() + positions.size.toLong() * (replacement.length - query.length) > 1024 * 1024) status = "替换后的内容超出容量"
                            else {
                                val count = positions.size
                                value = TextFieldValue(value.text.replace(query, replacement))
                                current = -1; status = "已替换 $count 处"
                            }
                        }, enabled = !sending) { Text("全部替换") }
                        TextButton(onClick = { search = false }) { Text("关闭搜索") }
                        Text("搜索结果: ${positions.size}", modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
                OutlinedTextField(value, {
                    if (it.text.length <= 1024 * 1024) value = it else status = "消息内容超出容量"
                }, readOnly = !editing || sending || !ready,
                    modifier = Modifier.fillMaxWidth().weight(1f), textStyle = MaterialTheme.typography.bodyLarge)
                if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { if (!editing) editing = true else showSearch() }, enabled = ready && !sending) { Text(if (editing) "搜索" else "编辑") }
                    TextButton(onClick = { copy(editing) }, enabled = ready && !sending) { Text("复制") }
                    TextButton(onClick = { if (editing) send() else finish() }, enabled = !sending) { Text(if (sending) "发送中" else if (editing) "发送" else "关闭") }
                }
            }
        }
    }

    private fun releaseRemote() {
        if (released) return
        released = true
        try { remote?.send(0, null) } catch (_: RuntimeException) { }
        remote = null; chunkReply = null; sendGeneration++
        clearChunks()
        original = ""; initial = ""; value = TextFieldValue(); mentions = emptyList()
        main.removeCallbacksAndMessages(null)
    }
    override fun onResume() { super.onResume(); session.check() }
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean =
        if (session.check()) super.dispatchTouchEvent(event) else true
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        if (session.check()) super.dispatchKeyEvent(event) else true
    override fun onDestroy() { releaseRemote(); session.close(); super.onDestroy() }
}
