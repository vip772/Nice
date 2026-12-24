package com.nice.mm.runtime.host.voice

import android.app.Activity
import android.media.MediaPlayer
import android.os.SystemClock
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import com.nice.mm.core.feature.VoicePlaybackTakeoverSettings as T
import com.nice.mm.runtime.config.ForwardPickerProtocol as P
import java.lang.ref.WeakReference

/** One main-thread session per handoff. An old reply never addresses a replacement player. */
internal class FloatingVoiceHost(
    private val control: Messenger?,
    private val main: VoiceMainQueue,
    private val placement: FloatingVoiceView.Placement,
    private val current: () -> Boolean,
    private val report: (Throwable) -> Unit,
    private val retired: (FloatingVoiceHost) -> Unit,
    private var local: MediaPlayer? = null,
) : AutoCloseable {
    private var screen = WeakReference<Activity>(null)
    private var child = WeakReference<FloatingVoiceView>(null)
    private var pausedScreen = WeakReference<Activity>(null)
    private var attached = false
    private var linked = false
    private var closed = false
    private var pending = false
    private var style = T.ICON
    private var position = 0
    private var duration = 0
    private var speed = 0f
    private var sample = 0L
    private val replies: Handler = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(message: Message) {
            if (closed) return
            if (message.what == P.FLOAT_CLOSE || !current()) { close(); return }
            if (message.what != P.FLOAT_STATE) return
            if (!attached) {
                main.cancel("float-attach")
                attached = true
            }
            pending = false
            duration = message.arg2.coerceAtLeast(0)
            position = message.arg1.coerceIn(0, duration)
            speed = message.data.getFloat("speed")
            sample = message.data.getLong("sample")
            render()
        }
    }
    private val death = IBinder.DeathRecipient { replies.post { close() } }

    // A direct tap has a prepared player in this process. Attach before starting any sound.
    fun play(activity: Activity, initialStyle: String, knownDuration: Int): Boolean {
        val player = checkNotNull(local)
        try {
            style = initialStyle
            duration = player.duration.takeIf { it > 0 } ?: knownDuration
            player.setOnPreparedListener(null)
            player.setOnCompletionListener { close() }
            player.setOnErrorListener { _, _, _ -> close(); true }
            attached = true
            resume(activity)
            if (closed) return false
            player.start()
            speed = 1f
            sample = SystemClock.uptimeMillis()
            render()
            return true
        } catch (failure: RuntimeException) {
            report(failure)
            close()
            return false
        }
    }
    fun start(activity: Activity, initialStyle: String) {
        val control = checkNotNull(control)
        style = initialStyle
        // A valid Binder can outlive a player which finished before it received FLOAT_ATTACH.
        if (!main.post("float-attach", P.FLOAT_TIMEOUT_MS, ::close)) { close(); return }
        try {
            control.binder.linkToDeath(death, 0)
            linked = true
            pending = true
            control.send(Message.obtain(null, P.FLOAT_ATTACH).apply { replyTo = Messenger(replies) })
        } catch (_: RemoteException) { close(); return }
        resume(activity)
    }

    private fun command(code: Int, value: Int = 0) {
        if (closed) return
        if (!current()) { close(); return }
        val control = control
        if (control == null) {
            val player = local ?: return
            try {
                if (code == P.FLOAT_SEEK) {
                    position = value.coerceIn(0, duration)
                    player.seekTo(position)
                } else {
                    if (code == P.FLOAT_TOGGLE && speed == 0f) {
                        player.start()
                        speed = 1f
                    } else if (speed > 0f) {
                        player.pause()
                        speed = 0f
                    }
                    position = player.currentPosition.coerceIn(0, duration)
                }
                sample = SystemClock.uptimeMillis()
                render()
            } catch (failure: RuntimeException) {
                report(failure)
                close()
            }
            return
        }
        if (pending && code != P.FLOAT_PAUSE) return
        pending = true
        try { control.send(Message.obtain(null, code, value, 0)) }
        catch (_: RemoteException) { close() }
    }

    fun restyle(next: String?) {
        if (next == null) { close(); return }
        style = next
        render()
    }

    private fun render() {
        if (!attached || closed) return
        val activity = screen.get() ?: return
        if (activity.isDestroyed || activity.isFinishing) { close(); return }
        try {
            val existing = child.get()
            val view = existing ?: FloatingVoiceView(activity, placement,
                { command(P.FLOAT_TOGGLE) }, { command(P.FLOAT_SEEK, it) })
            view.display(style == T.CAPSULE, position, duration, speed, sample)
            if (existing == null) {
                val decor = activity.window.decorView as? ViewGroup ?: run { close(); return }
                child = WeakReference(view)
                decor.addView(view, WRAP_CONTENT, WRAP_CONTENT)
            }
        } catch (failure: RuntimeException) {
            report(failure)
            close()
        }
    }
    fun resume(activity: Activity) {
        if (closed || screen.get() === activity) return
        if (!current() || activity.isDestroyed || activity.isFinishing) { close(); return }
        if (!detach()) { close(); return }
        pausedScreen.clear()
        screen = WeakReference(activity)
        render()
    }
    fun pause(activity: Activity) {
        if (screen.get() !== activity) return
        pausedScreen = WeakReference(activity)
        if (!detach()) close()
    }
    fun destroyed(activity: Activity) {
        if (screen.get() === activity || pausedScreen.get() === activity) close()
    }
    fun stopped() {
        // Activity-to-Activity transitions have a resumed destination by the time the old window stops.
        if (screen.get() == null && (speed > 0 || pending)) command(P.FLOAT_PAUSE)
    }

    private fun detach(): Boolean {
        val view = child.get()
        if (view != null) try {
            (view.parent as? ViewGroup)?.removeView(view)
        } catch (failure: RuntimeException) {
            report(failure)
            return false
        }
        child.clear()
        screen.clear()
        return true
    }

    override fun close() {
        if (!closed) {
            closed = true
            if (!attached) main.cancel("float-attach")
            pausedScreen.clear()
            replies.removeCallbacksAndMessages(null)
            val control = control
            if (control != null) {
                if (linked) runCatching { control.binder.unlinkToDeath(death, 0) }
                try { control.send(Message.obtain(null, P.FLOAT_CLOSE)) } catch (_: RemoteException) { }
            }
        }
        try {
            local?.release()
            local = null
        } catch (failure: RuntimeException) {
            report(failure)
        }
        // Keep ownership until the decor has actually released the control.
        if (detach() && local == null) retired(this)
    }
}
