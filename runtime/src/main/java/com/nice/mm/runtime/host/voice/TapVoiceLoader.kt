package com.nice.mm.runtime.host.voice

import android.app.Activity
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.ParcelFileDescriptor
import com.nice.mm.core.feature.FeatureContext
import java.lang.ref.WeakReference

/** The takeover owner serializes direct playback with its panel on the existing worker slot. */
internal class TapVoiceLoader(
    private val feature: FeatureContext,
    private val main: VoiceMainQueue,
    private val source: VoicePreviewSource,
    private val audio: VoicePlaybackAudio,
    private val current: () -> Boolean,
    private val play: (Activity, MediaPlayer, Int) -> Boolean,
    private val afterExit: () -> Unit,
) {
    private class Request(val window: WeakReference<Activity>, val message: Any, val id: Long, val fallback: () -> Unit)

    @Volatile private var latest: Request? = null
    @Volatile private var working = false
    @Volatile private var staged: MediaPlayer? = null
    @Volatile private var descriptor: ParcelFileDescriptor? = null
    private var awaitingResult = false

    fun load(activity: Activity, message: Any, id: Long, fallback: () -> Unit): Boolean {
        val request = Request(WeakReference(activity), message, id, fallback)
        // An in-flight conversion owns the files until afterExit. Keep only the newest tap.
        latest = request
        if (awaitingResult) return true
        main.cancel("tap-timeout")
        if (release() && launch(request)) return true
        latest = null
        return false
    }

    private fun launch(request: Request): Boolean {
        awaitingResult = true
        working = true
        var duration = 0
        var ready = false
        try {
            feature.submit({
                fun live() = latest === request && current() && !Thread.currentThread().isInterrupted
                try {
                    if (!live()) return@submit
                    audio.cleanup()
                    val file = source.panelFile(request.message, request.id) ?: return@submit
                    val fd = audio.prepare(file, ::live) { duration = it.duration }
                    descriptor = fd
                    if (!live()) return@submit
                    val media = MediaPlayer()
                    staged = media
                    media.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    media.setDataSource(fd.fileDescriptor)
                    fd.close()
                    descriptor = null
                    ready = true
                } catch (_: VoicePlaybackAudio.Unavailable) {
                    // A current row can still use the native download or playback path.
                } catch (error: Exception) {
                    if (live()) feature.report(error)
                } catch (error: LinkageError) {
                    feature.report(error)
                } finally {
                    try { audio.cleanup() } catch (error: Exception) { feature.reportCleanup(error) }
                }
            }, {
                working = false
                try {
                    if (!main.post("tap-ready") { deliver(request, ready, duration) }) {
                        // UI cleanup may have run while the worker was still setting the data source.
                        release()
                        if (feature.isActive) feature.requestReinstallation()
                    }
                } finally { afterExit() }
            })
            return true
        } catch (error: RuntimeException) {
            awaitingResult = false
            working = false
            feature.report(error)
            return false
        }
    }

    private fun valid(request: Request) = latest === request && current() &&
        source.messageId(request.message) == request.id && request.window.get()?.let { !it.isDestroyed && !it.isFinishing } == true

    private fun deliver(request: Request, ready: Boolean, duration: Int) {
        awaitingResult = false
        val next = latest
        if (next !== request) {
            val released = release()
            if (next != null && (!valid(next) || !released || !launch(next))) fail(next)
            return
        }
        val media = staged
        if (!ready || media == null || !valid(request)) { fail(request); return }
        try {
            media.setOnPreparedListener {
                if (latest !== request || staged !== it) return@setOnPreparedListener
                val window = request.window.get()
                if (window == null || !valid(request)) { cancel(); return@setOnPreparedListener }
                main.cancel("tap-timeout")
                latest = null
                staged = null // The floating host now owns release, including failed attachment.
                if (!play(window, it, duration) && current()) request.fallback()
            }
            media.setOnErrorListener { _, _, _ -> fail(request); true }
            if (!main.post("tap-timeout", 10_000) { fail(request) }) { fail(request); return }
            media.prepareAsync()
        } catch (error: RuntimeException) {
            feature.report(error)
            fail(request)
        }
    }

    private fun fail(request: Request) {
        if (latest !== request) return
        val retry = valid(request)
        cancel()
        if (retry) request.fallback()
    }

    fun cancel(activity: Activity? = null) {
        if (activity != null && latest?.window?.get() !== activity) return
        latest = null
        main.cancel("tap-timeout")
        if (!working) release()
    }

    @Synchronized private fun release(): Boolean {
        try { descriptor?.close(); descriptor = null } catch (error: Exception) { feature.reportCleanup(error) }
        try { staged?.release(); staged = null } catch (error: RuntimeException) { feature.reportCleanup(error) }
        return staged == null && descriptor == null
    }

    fun clean() = !working && latest == null && staged == null && descriptor == null
    fun running() = working
}
