package com.nice.mm

import android.os.Bundle
import android.os.ResultReceiver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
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
    private data class Roster(val labels: Array<String>, val aliases: Array<String>,
                              val avatars: Array<String>?, val initial: IntArray?)
    private var avatarLoader: ForwardAvatarLoader? = null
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
        val specified = intent.getBooleanExtra(Protocol.SPECIFIED, false)
        val pickerVersion = intent.getIntExtra(Protocol.VERSION_EXTRA, 0)
        if (specified && pickerVersion != Protocol.VERSION) { finishChoice(Protocol.CANCEL); return }
        if (specified) picking = true
        avatarLoader = ForwardAvatarLoader()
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
                val avatars = data?.getStringArray(Protocol.AVATARS)
                val initial = if (specified) data?.getIntArray(Protocol.INITIAL) else null
                if (labels == null || aliases == null || !(if (specified)
                    Protocol.validSpecified(labels, aliases, avatars, initial)
                    else Protocol.validRoster(labels, aliases) &&
                        (avatars == null || Protocol.validAvatars(avatars, labels.size))))
                    owner.failed = true
                else owner.roster = Roster(labels, aliases, avatars, initial)
            }
        }
        target.send(Protocol.ATTACHED, Bundle().apply {
            putParcelable("dismiss", com.nice.mm.runtime.config.ReceiverTransport.remote(dismiss))
        })
        if (specified) target.send(Protocol.LOAD, null)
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
                ) else {
                    val rows = roster
                    val loader = avatarLoader
                    val urls = rows?.avatars
                    val avatar: (@Composable (Int) -> Unit)? = if (loader != null && urls != null)
                        { index -> PickedMemberAvatar(urls[index], loader) } else null
                    EmojiMemberPicker(
                        labels = rows?.labels, aliases = rows?.aliases, failed = failed,
                        onAll = { if (!specified && rows != null) finishChoice(Protocol.ALL) },
                        onSend = { indexes ->
                            if (rows != null && (specified || indexes.isNotEmpty())) finishChoice(
                                if (specified) Protocol.SAVE_SPECIFIED else Protocol.SELECTED,
                                Bundle().apply { putIntArray(Protocol.INDEXES, indexes) }
                            )
                        },
                        onDismiss = { finishChoice(Protocol.CANCEL) },
                        saveOnly = specified, initial = rows?.initial, avatar = avatar
                    )
                }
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
        avatarLoader?.close()
        avatarLoader = null
        session.close()
        super.onDestroy()
    }
}
