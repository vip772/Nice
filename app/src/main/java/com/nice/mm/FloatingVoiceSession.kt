package com.nice.mm

import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.os.ResultReceiver
import android.os.SystemClock
import com.nice.mm.runtime.config.ForwardPickerProtocol as P

/** Takes the prepared player, never the Activity, its descriptor or the waveform. Main thread only. */
internal class FloatingVoiceSession private constructor(private val player: ForwardVoicePlayer) {
    private var host: Messenger? = null
    private var closed = false
    private val commands: Handler = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(message: Message) {
            if (closed) return
            try {
                when (message.what) {
                    P.FLOAT_CLOSE -> { close(); return }
                    P.FLOAT_ATTACH -> {
                        if (host != null) return
                        val endpoint = message.replyTo ?: return
                        endpoint.binder.linkToDeath(death, 0)
                        host = endpoint
                        removeCallbacks(timeout)
                    }
                    P.FLOAT_TOGGLE -> if (host != null) player.toggle()
                    P.FLOAT_PAUSE -> if (host != null) player.pause()
                    P.FLOAT_SEEK -> if (host != null) player.seekTo(message.arg1)
                    else -> return
                }
                host?.send(Message.obtain(null, P.FLOAT_STATE, player.position, player.duration).apply {
                    data = Bundle().apply {
                        putLong("sample", SystemClock.uptimeMillis())
                        putFloat("speed", if (player.playing) player.rate else 0f)
                    }
                })
            } catch (_: RemoteException) { close() }
        }
    }
    private val timeout = Runnable { close() }
    private val death: IBinder.DeathRecipient = IBinder.DeathRecipient { commands.post(timeout) }

    private fun close() {
        if (closed) return
        closed = true
        if (current === this) current = null
        commands.removeCallbacksAndMessages(null)
        val endpoint = host
        host = null
        player.close()
        if (endpoint != null) {
            runCatching { endpoint.binder.unlinkToDeath(death, 0) }
            try { endpoint.send(Message.obtain(null, P.FLOAT_CLOSE)) } catch (_: RemoteException) { }
        }
    }

    companion object {
        private var current: FloatingVoiceSession? = null

        fun transfer(player: ForwardVoicePlayer, target: ResultReceiver, revision: Int): Boolean {
            current?.close()
            val session = FloatingVoiceSession(player)
            current = session
            return try {
                player.detach(session::close)
                // ResultReceiver has no delivery result. An obsolete or rejected window cannot keep audio alive.
                check(session.commands.postDelayed(session.timeout, P.FLOAT_TIMEOUT_MS))
                target.send(P.FLOAT_PLAYBACK, Bundle().apply {
                    putInt("revision", revision)
                    putParcelable(P.FLOAT_CONTROL, Messenger(session.commands))
                })
                true
            } catch (_: RuntimeException) {
                session.close()
                false
            }
        }
    }
}
