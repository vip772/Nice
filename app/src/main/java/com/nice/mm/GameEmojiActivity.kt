package com.nice.mm

import android.os.Bundle
import android.os.Handler
import android.os.ResultReceiver
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nice.mm.runtime.config.ReceiverTransport
import com.nice.mm.ui.choice.CapsuleChoiceOverlay
import com.nice.mm.ui.choice.CapsuleChoices
import com.nice.mm.ui.theme.NiceTheme
import com.nice.mm.runtime.host.monet.MonetUiTheme

/** Transparent shared capsules. Close before replying so later send choices never overlap. */
class GameEmojiActivity : ComponentActivity() {
    private var delivered = false
    private var choicesVisible by mutableStateOf(true)
    private val session = HostSession(this) { delivered = true; choicesVisible = false }
    private var target: ResultReceiver? = null
    private val dispatch = Handler(android.os.Looper.getMainLooper())

    private fun complete(value: Int) {
        if (delivered) return
        delivered = true
        choicesVisible = false
        val reply = target.takeIf { session.check() }
        target = null
        finish()
        if (reply != null && !dispatch.post { reply.send(value, null) }) reply.send(value, null)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!session.attach(intent)) return
        @Suppress("DEPRECATION")
        val receiver = intent.getParcelableExtra<ResultReceiver>("game_reply")
        val type = intent.getIntExtra("game_type", 0)
        if (receiver == null || type !in 1..2) { delivered = true; finish(); return }
        val choices = CapsuleChoices.game(type)
        target = receiver
        window.setBackgroundDrawableResource(android.R.color.transparent)
        val page = java.lang.ref.WeakReference(this)
        val dismiss = object : ResultReceiver(Handler(mainLooper)) {
            override fun onReceiveResult(code: Int, data: Bundle?) { page.get()?.complete(-1) }
        }
        receiver.send(100, Bundle().apply { putParcelable("dismiss", ReceiverTransport.remote(dismiss)) })
        val theme = MonetUiTheme.fromIntent(intent)
        setContent {
            NiceTheme(theme) {
                BackHandler { complete(-1) }
                if (choicesVisible) CapsuleChoiceOverlay(
                    choices = choices,
                    onSelect = ::complete,
                    onDismiss = { complete(-1) }
                )
            }
        }
    }

    override fun onResume() { super.onResume(); session.check() }
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean =
        if (session.check()) super.dispatchTouchEvent(event) else true

    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        if (session.check()) super.dispatchKeyEvent(event) else true

    override fun onDestroy() {
        if (isFinishing && !delivered) complete(-1)
        target = null
        session.close()
        super.onDestroy()
    }
}