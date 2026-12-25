package com.nice.mm.runtime.host.voice

import android.media.AudioAttributes
import android.media.MediaPlayer
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.config.VoicePanelProtocol as P
import com.nice.mm.runtime.host.forward.VoiceTransferFiles.PanelAudio

/** Only the worker stages a descriptor. The panel's existing main queue owns playback. */
internal class VoicePanelPlayer(private val feature: FeatureContext) {
    @Volatile private var audio: PanelAudio? = null
    @Volatile private var player: MediaPlayer? = null

    val rates: String get() = audio?.rates.orEmpty()
    fun stage(local: PanelAudio, current: () -> Boolean) {
        audio = local
        // Cancellation may have already drained the main queue during the conversion.
        if (!current()) releaseAudio()
    }

    var index = -1
        private set
    var state = P.IDLE
        private set

    fun play(row: Int, url: String?, live: () -> Boolean, changed: (failed: Boolean) -> Unit) {
        fun finish(failed: Boolean) {
            stop()
            if (live()) changed(failed)
        }
        try {
            val media = MediaPlayer()
            player = media
            index = row
            state = P.PREPARING
            media.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(if (url == null) AudioAttributes.CONTENT_TYPE_SPEECH else AudioAttributes.CONTENT_TYPE_MUSIC)
                .build())
            if (url == null) media.setDataSource(checkNotNull(audio).descriptor.fileDescriptor)
            else media.setDataSource(url)
            media.setOnPreparedListener { prepared ->
                if (player !== prepared || state != P.PREPARING) return@setOnPreparedListener
                if (!live()) {
                    stop()
                    return@setOnPreparedListener
                }
                try {
                    prepared.start()
                    state = P.PLAYING
                } catch (_: RuntimeException) {
                    finish(true)
                    return@setOnPreparedListener
                }
                changed(false)
            }
            media.setOnCompletionListener { if (player === it && state != P.IDLE) finish(false) }
            media.setOnErrorListener { broken, _, _ ->
                if (player === broken && state != P.IDLE) finish(true)
                true
            }
            media.prepareAsync()
        } catch (_: Exception) {
            finish(true)
            return
        }
        if (state == P.PREPARING) changed(false)
    }

    // A completion racing a tap must not restart the clip or toggle another row.
    fun toggle(row: Int): Boolean {
        val media = player ?: return true
        if (index != row) return true
        try {
            when (state) {
                P.PLAYING -> {
                    media.pause()
                    state = P.PAUSED
                }
                P.PAUSED -> {
                    media.start()
                    state = P.PLAYING
                }
            }
        } catch (_: RuntimeException) {
            stop()
            return false
        }
        return true
    }

    fun stop(): Boolean {
        state = P.IDLE
        index = -1
        try {
            player?.release()
            player = null
        } catch (e: RuntimeException) {
            feature.reportCleanup(e)
            return false
        }
        return releaseAudio()
    }

    @Synchronized private fun releaseAudio(): Boolean {
        val local = audio ?: return true
        return try {
            local.close()
            audio = null
            true
        } catch (e: Exception) {
            feature.reportCleanup(e)
            false
        }
    }

    fun clean() = player == null && audio == null
}
