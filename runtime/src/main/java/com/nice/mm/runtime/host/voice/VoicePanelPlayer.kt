package com.nice.mm.runtime.host.voice

import android.media.AudioAttributes
import android.media.MediaPlayer
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.forward.VoiceTransferFiles.PanelAudio

/** Only the worker stages a descriptor. The panel's existing main queue owns playback. */
internal class VoicePanelPlayer(private val feature: FeatureContext) {
    @Volatile private var audio: PanelAudio? = null
    @Volatile private var player: MediaPlayer? = null

    fun stage(local: PanelAudio, current: () -> Boolean) {
        audio = local
        // Cancellation may have already drained the main queue during the conversion.
        if (!current()) releaseAudio()
    }

    fun play(url: String?, live: () -> Boolean, failed: () -> Unit) {
        try {
            val media = MediaPlayer()
            player = media
            media.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(if (url == null) AudioAttributes.CONTENT_TYPE_SPEECH else AudioAttributes.CONTENT_TYPE_MUSIC)
                .build())
            if (url == null) media.setDataSource(checkNotNull(audio).descriptor.fileDescriptor)
            else media.setDataSource(url)
            media.setOnPreparedListener { prepared ->
                if (player !== prepared) return@setOnPreparedListener
                if (!live()) stop()
                else try { prepared.start() } catch (_: RuntimeException) { stop(); failed() }
            }
            media.setOnCompletionListener { if (player === it) stop() }
            media.setOnErrorListener { broken, _, _ ->
                if (player === broken) {
                    stop()
                    if (live()) failed()
                }
                true
            }
            media.prepareAsync()
        } catch (_: Exception) {
            stop()
            failed()
        }
    }

    fun stop(): Boolean {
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
