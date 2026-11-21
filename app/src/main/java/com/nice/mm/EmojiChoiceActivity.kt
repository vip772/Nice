package com.nice.mm

import android.os.Bundle
import android.os.ResultReceiver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import com.nice.mm.ui.choice.CapsuleChoiceOverlay
import com.nice.mm.ui.choice.CapsuleChoices
import com.nice.mm.ui.theme.NiceTheme
import com.nice.mm.runtime.host.monet.MonetUiTheme

/** Translucent Compose surface; no host theme or framework AlertDialog is involved. */
class EmojiChoiceActivity : ComponentActivity() {
    private var delivered = false
    private val session = HostSession(this) { delivered = true }
    @Suppress("DEPRECATION")
    private fun finishChoice(index: Int) {
        if (!delivered && session.check()) {
            delivered = true
            intent.getParcelableExtra<ResultReceiver>("choice")?.send(index, null)
        }
        finish()
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (!session.attach(intent)) return
        window.setBackgroundDrawableResource(android.R.color.transparent)
        @Suppress("DEPRECATION")
        val target = intent.getParcelableExtra<ResultReceiver>("choice")
        if (target == null) { finish(); return }
        val page = java.lang.ref.WeakReference(this)
        val dismiss = object : ResultReceiver(android.os.Handler(mainLooper)) {
            override fun onReceiveResult(code: Int, data: Bundle?) { page.get()?.finishChoice(-1) }
        }
        target.send(2, Bundle().apply {
            putParcelable("dismiss", com.nice.mm.runtime.config.ReceiverTransport.remote(dismiss))
        })
        val theme = MonetUiTheme.fromIntent(intent)
        setContent {
            NiceTheme(theme) {
                BackHandler { finishChoice(-1) }
                CapsuleChoiceOverlay(
                    choices = CapsuleChoices.mention,
                    onSelect = ::finishChoice,
                    onDismiss = { finishChoice(-1) }
                )
            }
        }
    }
    override fun onResume() {
        super.onResume()
        session.check()
    }
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (!session.check()) return true
        return super.dispatchTouchEvent(event)
    }
    // Framework Window.Callback override; retain AndroidX dispatch after the session guard.
    // AndroidX core restricts its implementation; this override must delegate to it.
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (!session.check()) return true
        return super.dispatchKeyEvent(event)
    }
    override fun onDestroy() {
        if (isFinishing && !delivered) finishChoice(-1)
        session.close()
        super.onDestroy()
    }
}
