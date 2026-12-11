package com.nice.mm

import android.os.Bundle
import android.os.ResultReceiver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nice.mm.ui.choice.CapsuleChoiceOverlay
import com.nice.mm.ui.choice.CapsuleChoices
import com.nice.mm.ui.theme.NiceTheme
import com.nice.mm.runtime.config.EmojiChoiceProtocol as Protocol
import com.nice.mm.runtime.host.monet.MonetUiTheme

/** Translucent Compose surface; no host theme or framework AlertDialog is involved. */
class EmojiChoiceActivity : ComponentActivity() {
    private data class Roster(val labels: Array<String>, val aliases: Array<String>)
    private var delivered = false
    private var picking by mutableStateOf(false)
    private var failed by mutableStateOf(false)
    private var roster by mutableStateOf<Roster?>(null)
    private val session = HostSession(this) { delivered = true }
    @Suppress("DEPRECATION")
    private fun finishChoice(index: Int, data: Bundle? = null) {
        if (!delivered && session.check()) {
            delivered = true
            intent.getParcelableExtra<ResultReceiver>("choice")?.send(index, data)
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
            override fun onReceiveResult(code: Int, data: Bundle?) {
                val owner = page.get() ?: return
                if (owner.delivered || owner.isFinishing || !owner.session.check()) return
                if (code == Protocol.DISMISS) { owner.finishChoice(Protocol.CANCEL); return }
                if (!owner.picking || owner.roster != null || owner.failed) return
                if (code == Protocol.LOAD_FAILED) { owner.failed = true; return }
                if (code != Protocol.ROSTER) return
                val labels = data?.getStringArray(Protocol.LABELS)
                val aliases = data?.getStringArray(Protocol.ALIASES)
                if (labels == null || aliases == null || !Protocol.validRoster(labels, aliases)) owner.failed = true
                else owner.roster = Roster(labels, aliases)
            }
        }
        target.send(Protocol.ATTACHED, Bundle().apply {
            putParcelable("dismiss", com.nice.mm.runtime.config.ReceiverTransport.remote(dismiss))
        })
        val pickerVersion = intent.getIntExtra(Protocol.VERSION_EXTRA, 0)
        val theme = MonetUiTheme.fromIntent(intent)
        setContent {
            NiceTheme(theme) {
                BackHandler { finishChoice(Protocol.CANCEL) }
                if (!picking) CapsuleChoiceOverlay(
                    choices = CapsuleChoices.mention,
                    onSelect = { choice ->
                        if (choice != Protocol.SELECTED || pickerVersion == 0) finishChoice(choice)
                        else if (pickerVersion != Protocol.VERSION) finishChoice(Protocol.CANCEL)
                        else if (!delivered && !picking && session.check()) {
                            picking = true
                            target.send(Protocol.LOAD, null)
                        }
                    },
                    onDismiss = { finishChoice(Protocol.CANCEL) }
                ) else EmojiMemberPicker(
                    labels = roster?.labels, aliases = roster?.aliases, failed = failed,
                    onAll = { if (roster != null) finishChoice(Protocol.ALL) },
                    onSend = { rows ->
                        if (roster != null && rows.isNotEmpty()) finishChoice(Protocol.SELECTED, Bundle().apply {
                            putIntArray(Protocol.INDEXES, rows)
                        })
                    },
                    onDismiss = { finishChoice(Protocol.CANCEL) }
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
        if (isFinishing && !delivered) finishChoice(Protocol.CANCEL)
        roster = null
        session.close()
        super.onDestroy()
    }
}
