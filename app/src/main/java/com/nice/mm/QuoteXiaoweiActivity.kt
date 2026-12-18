package com.nice.mm

import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.ResultReceiver
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nice.mm.runtime.config.QuoteXiaoweiProtocol as P
import com.nice.mm.runtime.config.ReceiverTransport
import com.nice.mm.runtime.host.monet.MonetUiTheme
import com.nice.mm.ui.theme.NiceTheme
import com.nice.mm.ui.xiaowei.QuoteImageLoader
import com.nice.mm.ui.xiaowei.QuoteXiaoweiUiState
import com.nice.mm.ui.xiaowei.QuoteXiaoweiWindow
import java.lang.ref.WeakReference

/** Ephemeral host operation. Images/prompt never enter saved state, settings or diagnostics. */
class QuoteXiaoweiActivity : ComponentActivity() {
    private val main = Handler(Looper.getMainLooper())
    private val session = HostSession(this) { release() }
    private var remote: ResultReceiver? = null
    private var loader: QuoteImageLoader? = null
    private var operation = ""
    private var revision = -1
    private var originalRequested = false
    private var resultRequested = false
    private var pendingDecodes = 0
    private var released = false
    private var failed = false
    private val windowLifetime = Binder()
    private var closeSent = false
    private var answerComplete = false
    private var resultDrawn = false
    private var resumed = false
    private var contentDrawn = false
    private var presentationQueued = false
    private var acknowledgedAnswer = -1
    private var drawnRevision = -1
    private var presented = false
    private var operationWaitArmed = false
    private var view by mutableStateOf(QuoteXiaoweiUiState())
    private val timeout = Runnable {
        if (view.sendAttempted) view = view.copy(message = "发送结果尚未确认，请查看原聊天；本窗口不会重复发送")
        else if (view.status == P.PROCESSING && view.answer.isNotBlank()) {
            // Stop observing without losing a delivered answer or requesting another turn.
            closeRemote()
            view = view.copy(status = P.FAILED, textReply = false, message = "已停止接收本次后续结果")
        }
        else if (view.status == P.PROCESSING) fail("问小薇超过 5 分钟仍未返回结果，请查看微信助手，本次不会自动重发")
        else if (view.status == P.PREPARING) fail("引用内容准备超过 5 分钟仍未完成，请检查微信状态")
        else fail("连接微信超时，请关闭后重新引用")
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!session.attach(intent)) return
        operation = intent.getStringExtra(P.OPERATION).orEmpty()
        remote = try { intent.getParcelableExtra(P.EXTRA) } catch (_: RuntimeException) { null }
        if (intent.getIntExtra(P.VERSION_KEY, -1) != P.VERSION || operation.isBlank() || operation.length > 128 || remote == null) {
            finish(); return
        }
        window.setBackgroundDrawableResource(android.R.color.transparent)
        enableEdgeToEdge()
        val theme = MonetUiTheme.fromIntent(intent)
        setContent {
            NiceTheme(theme) {
                BackHandler { finish() }
                val state = view
                QuoteXiaoweiWindow(state, { send(state) }, ::finish, { drawn(state.revision) }, { checkImage(state) })
            }
        }
        val weak = WeakReference(this)
        val reply = ReceiverTransport.remote(object : ResultReceiver(main) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                // Take both fds before checking the weak owner; all late/invalid deliveries close them.
                val original = descriptor(data, P.ORIGINAL)
                val result = descriptor(data, P.RESULT)
                val page = weak.get()
                if (page == null) { closeDescriptor(original); closeDescriptor(result) }
                else page.receive(code, data, original, result)
            }
        })
        try {
            remote?.send(P.CONNECT, identity().apply {
                putParcelable(P.REPLY, reply)
                putBinder(P.WINDOW, windowLifetime)
            })
            main.postDelayed(timeout, P.CONNECT_TIMEOUT_MS)
        } catch (_: RuntimeException) { fail("无法连接微信，请关闭后重试") }
    }

    private fun receive(code: Int, data: Bundle?, originalFd: ParcelFileDescriptor?, resultFd: ParcelFileDescriptor?) {
        var original = originalFd
        var result = resultFd
        try {
            if (released || failed || closeSent || !session.check() || code != P.STATE || data == null ||
                data.getString(P.OPERATION) != operation || data.getInt(P.VERSION_KEY, -1) != P.VERSION) return
            val nextRevision = data.getInt(P.REVISION, -1)
            val status = data.getInt(P.STATUS, -1)
            val nextMessage = data.getString(P.MESSAGE).orEmpty().take(P.MAX_MESSAGE_CHARS)
            val textSource = data.getInt(P.TEXT_SOURCE, if (view.textSource) 1 else 0) == 1
            val question = data.getString(P.QUESTION) ?: view.question
            val answer = data.getString(P.ANSWER) ?: view.answer
            // A one-shot original can arrive behind a newer text or result revision. Its identity
            // belongs to the operation. Never roll back the displayed answer or accept a stale result.
            if (nextRevision in 1 until revision && status == P.PROCESSING && view.status in P.PROCESSING..P.READY &&
                !view.textSource && !textSource && original != null && !originalRequested) {
                originalRequested = true
                val accepted = original; original = null
                if (view.status == P.READY && resultRequested) main.removeCallbacks(timeout)
                decode(accepted, data.getLong(P.ORIGINAL_BYTES, -1), true)
                return
            }
            if (nextRevision < 0 || nextRevision < revision || status !in P.PREPARING..P.CLOSED || status < view.status ||
                nextRevision == revision && status != view.status ||
                status in P.SENDING..P.SENT && !view.sendAttempted) return
            val ended = data.getInt(P.ANSWER_COMPLETE, 0) == 1
            val textReply = data.getInt(P.TEXT_REPLY, 0) == 1 && status == P.PROCESSING && (!textSource || ended)
            if (textReply == view.textReply && ended == answerComplete && nextRevision == revision && (original == null || originalRequested) &&
                (result == null || resultRequested || status != P.READY) && nextMessage == view.message &&
                textSource == view.textSource && question == view.question && answer == view.answer) return
            if (ended != answerComplete || nextRevision != revision || answer != view.answer) resultDrawn = false
            answerComplete = ended
            // A newer unsent revision proves the older request lost the host's atomic check.
            val superseded = view.sendAttempted && nextRevision > revision && status <= P.READY
            revision = nextRevision
            if (superseded) operationWaitArmed = false
            if (status == P.PREPARING || status == P.PROCESSING && !ended) {
                if (!operationWaitArmed) {
                    main.removeCallbacks(timeout)
                    if (!main.postDelayed(timeout, P.PROCESSING_TIMEOUT_MS)) {
                        fail("无法等待微信问小薇的处理结果；本次不会自动重发")
                        return
                    }
                    operationWaitArmed = true
                }
            } else {
                main.removeCallbacks(timeout)
                operationWaitArmed = false
            }
            if (status == P.CLOSED) { closeSent = true; finish(); return }
            val prompt = data.getString(P.PROMPT) ?: view.prompt
            if (prompt.length > P.MAX_PROMPT_CHARS || question.length > P.MAX_QUOTE_CHARS ||
                answer.length > P.MAX_ANSWER_CHARS) { fail("引用内容或回答过长"); return }
            val message = nextMessage.ifBlank { defaultMessage(status) }
            if (status == P.FAILED) { fail(message); return }
            view = view.copy(status = status, revision = revision, textReply = textReply,
                sendAttempted = view.sendAttempted && !superseded, message = message, prompt = prompt,
                textSource = textSource, question = question, answer = answer)
            if (status == P.SENT) { finish(); return }
            if (!textSource && original != null && !originalRequested) {
                originalRequested = true
                val accepted = original; original = null
                decode(accepted, data.getLong(P.ORIGINAL_BYTES, -1), true)
            }
            if (!failed && result != null && !resultRequested && status == P.READY) {
                resultRequested = true
                val accepted = result; result = null
                decode(accepted, data.getLong(P.RESULT_BYTES, -1), false)
            }
            // Same-revision progress text and one-shot media descriptors can arrive independently.
            if (!failed && status == P.READY && ((!textSource && !originalRequested) || !resultRequested)) main.postDelayed(timeout, 10_000)
            if (!failed && status == P.SENDING) main.postDelayed(timeout, 20_000)
        } catch (_: RuntimeException) { fail("问小薇会话已失效，请关闭后重试") }
        finally { closeDescriptor(original); closeDescriptor(result) }
    }

    private fun decode(source: ParcelFileDescriptor, bytes: Long, original: Boolean) {
        // A text answer does not need an image owner, even while the previous decode is draining.
        val decoder = loader ?: QuoteImageLoader.open()?.also { loader = it }
        if (decoder == null) { closeDescriptor(source); fail("上一张图片仍在释放，请关闭后重试"); return }
        pendingDecodes++
        view = view.copy(decoding = true)
        val weak = WeakReference(this)
        val accepted = decoder.load(source, bytes) { image ->
            val page = weak.get()
            if (page == null || page.released || page.failed || !page.session.check()) image?.close()
            else {
                page.pendingDecodes--
                if (image == null) page.fail(if (original) "原图无法预览或超出图片容量" else "处理结果无法预览或超出图片容量")
                else page.view = if (original) page.view.copy(original = image, decoding = page.pendingDecodes != 0)
                    else page.view.copy(result = image, decoding = page.pendingDecodes != 0)
            }
        }
        if (!accepted) { pendingDecodes--; fail("图片预览容量已满，请关闭后重试") }
    }

    /** The sole SEND call site. A timeout or a host failure never rearms this button. */
    private fun send(displayed: QuoteXiaoweiUiState) {
        if (released || failed || closeSent || isFinishing || isDestroyed || !view.canSend || !session.check() ||
            !displayed.canSend || displayed.revision != revision || displayed.textReply != view.textReply) return
        view = view.copy(sendAttempted = true, message = "正在请求微信发送…")
        try {
            remote?.send(P.SEND, identity().apply {
                putInt(P.REVISION, displayed.revision)
                putInt(P.TEXT_REPLY, if (displayed.textReply) 1 else 0)
            })
            main.removeCallbacks(timeout)
            main.postDelayed(timeout, 20_000)
        } catch (_: RuntimeException) { fail("发送结果未确认，请查看原聊天；本窗口不会重复发送") }
    }

    private fun identity() = Bundle().apply { putInt(P.VERSION_KEY, P.VERSION); putString(P.OPERATION, operation) }

    /** Draw callbacks only enqueue one receipt; the receipt runs after the drawing stack returned. */
    private fun drawn(displayed: Int) {
        if (displayed != revision) return
        drawnRevision = displayed
        contentDrawn = true
        if (resumed && (view.status == P.READY && view.canSend || view.status == P.PROCESSING && answerComplete && view.answer.isNotBlank())) {
            resultDrawn = true
        }
        queuePresentation()
    }
    private fun checkImage(displayed: QuoteXiaoweiUiState) {
        if (released || failed || closeSent || !view.canCheckImage || displayed.revision != revision || !session.check()) return
        try {
            remote?.send(P.CHECK_IMAGE, identity().apply { putInt(P.REVISION, revision) })
            view = view.copy(message = "已请求检查本轮结果，收到图片后会自动显示")
        }
        catch (_: RuntimeException) { fail("问小薇窗口连接已失效，请关闭后重试") }
    }
    private fun needsAnswerReceipt() = drawnRevision == revision && acknowledgedAnswer != drawnRevision &&
        !view.textSource && !answerComplete && view.canCheckImage

    private fun queuePresentation() {
        if (released || failed || !resumed || (presented && !needsAnswerReceipt()) || presentationQueued) return
        presentationQueued = true
        if (!main.post {
                presentationQueued = false
                if (!released && !failed && resumed && contentDrawn && session.check()) {
                    presentation(true)
                    if (!closeSent && needsAnswerReceipt()) {
                        acknowledgedAnswer = drawnRevision
                        try { remote?.send(P.ANSWER_DRAWN, identity().apply { putInt(P.REVISION, drawnRevision) }) }
                        catch (_: RuntimeException) { fail("问小薇窗口连接已失效，请关闭后重试") }
                    }
                }
            }) presentationQueued = false
    }

    private fun presentation(visible: Boolean) {
        // Report a real stop even if the window stopped before its first drawing callback.
        if ((visible && presented) || released || closeSent) return
        presented = visible
        try { remote?.send(P.PRESENTATION, identity().apply { putInt(P.VISIBLE, if (visible) 1 else 0) }) }
        catch (_: RuntimeException) { fail("问小薇窗口连接已失效，请关闭后重试") }
    }

    private fun fail(message: String) {
        if (released || failed) return
        failed = true
        main.removeCallbacks(timeout)
        view = view.copy(status = P.FAILED, message = message, decoding = false)
        loader?.close()
        closeRemote()
    }

    private fun closeRemote() {
        if (closeSent || operation.isEmpty()) return
        closeSent = true
        try { remote?.send(P.CLOSE, identity()) } catch (_: RuntimeException) { }
    }

    private fun release() {
        if (released) return
        released = true
        closeRemote()
        remote = null
        main.removeCallbacksAndMessages(null)
        loader?.close(); loader = null
        val original = view.original
        val result = view.result
        view = QuoteXiaoweiUiState()
        original?.close(); result?.close()
    }

    override fun finish() { release(); super.finish() }
    override fun onResume() {
        super.onResume()
        resumed = true
        if (session.check() && contentDrawn) queuePresentation()
    }
    override fun onStop() {
        resumed = false
        // Leaving an already displayed result ends this turn even if Android retains the task.
        // A hidden request can resume until WeChat itself returns. Only the host owns the send tail.
        if (!released && resultDrawn && !view.sendAttempted) finish() else presentation(false)
        super.onStop()
    }
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean =
        if (!released && session.check()) super.dispatchTouchEvent(event) else true
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        if (!released && session.check()) super.dispatchKeyEvent(event) else true
    override fun onDestroy() { release(); session.close(); super.onDestroy() }

    private companion object {
        @Suppress("DEPRECATION")
        fun descriptor(data: Bundle?, key: String): ParcelFileDescriptor? =
            try { data?.getParcelable(key) } catch (_: RuntimeException) { null }
        fun closeDescriptor(fd: ParcelFileDescriptor?) { try { fd?.close() } catch (_: Exception) { } }
        fun defaultMessage(status: Int): String = when (status) {
            P.PREPARING -> "正在准备引用内容…"
            P.PROCESSING -> "小薇正在处理…"
            P.READY -> "处理完成，可拖动对比后发送"
            P.SENDING -> "正在请求微信发送…"
            P.SENT -> "已交给微信，请在原聊天确认"
            else -> "请求失败"
        }
    }
}
