package com.nice.mm

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nice.mm.core.feature.ChatToolbarSettings as S
import com.nice.mm.runtime.config.ReceiverTransport
import com.nice.mm.runtime.host.monet.MonetUiTheme
import com.nice.mm.ui.choice.CapsuleChoiceOverlay
import com.nice.mm.ui.choice.CapsuleChoices
import com.nice.mm.ui.theme.NiceTheme
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

/** Toolbar-only protocol: UTF-8 JSON in, one index out; never echo reply text over Binder. */
class ChatToolbarChoiceActivity : ComponentActivity() {
    private var delivered = false
    private var choicesVisible by mutableStateOf(false)
    private var choiceCount = 0
    private var target: ResultReceiver? = null
    private val dispatch = Handler(Looper.getMainLooper())
    private val session = HostSession(this) { complete(-1) }

    private fun complete(index: Int) {
        if (delivered) return
        val value = when {
            index !in 0 until choiceCount -> -1
            session.check() -> index
            else -> return
        }
        delivered = true
        choicesVisible = false
        val reply = target
        target = null
        finish()
        if (reply != null && !dispatch.post { reply.send(value, null) }) reply.send(value, null)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // Read the receiver before attaching so a rejected/dead host can still receive cancellation.
        @Suppress("DEPRECATION")
        val receiver = try {
            intent.getParcelableExtra<ResultReceiver>("chat_toolbar_choice")
        } catch (_: RuntimeException) {
            null
        }
        target = receiver
        if (receiver == null) { complete(-1); return }
        if (!session.attach(intent)) return
        val replies = loadReplies()
        if (replies == null) { complete(-1); return }
        choiceCount = replies.size
        val choices = CapsuleChoices.quickReplies(replies)
        window.setBackgroundDrawableResource(android.R.color.transparent)
        val page = java.lang.ref.WeakReference(this)
        val dismiss = object : ResultReceiver(Handler(mainLooper)) {
            override fun onReceiveResult(code: Int, data: Bundle?) { page.get()?.complete(-1) }
        }
        receiver.send(-2, Bundle().apply { putParcelable("dismiss", ReceiverTransport.remote(dismiss)) })
        if (delivered) return
        choicesVisible = true
        val theme = MonetUiTheme.fromIntent(intent)
        setContent {
            NiceTheme(theme) {
                BackHandler { complete(-1) }
                if (choicesVisible) CapsuleChoiceOverlay(
                    choices = choices,
                    onSelect = ::complete,
                    onDismiss = { complete(-1) },
                )
            }
        }
    }

    private fun loadReplies(): List<String>? = try {
        val bytes = intent.getByteArrayExtra("chat_toolbar_replies")
        if (bytes == null || bytes.isEmpty() || bytes.size > S.MAX_QUICK_REPLIES_JSON_BYTES) null
        else {
            val encoded = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
            // Loading preserves duplicate entries and their indices; saving would deduplicate them.
            S.loadQuickReplies(encoded).takeIf { it.isNotEmpty() }
        }
    } catch (_: CharacterCodingException) {
        null
    } catch (_: RuntimeException) {
        null
    }

    override fun onResume() { super.onResume(); session.check() }
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean =
        if (session.check()) super.dispatchTouchEvent(event) else true

    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        if (session.check()) super.dispatchKeyEvent(event) else true

    override fun onDestroy() {
        if (isFinishing && !delivered) complete(-1)
        delivered = true
        choicesVisible = false
        target = null
        session.close()
        super.onDestroy()
    }
}
