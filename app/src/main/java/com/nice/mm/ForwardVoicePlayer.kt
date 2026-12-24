package com.nice.mm

import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Window-owned playback; descriptor reads use a bounded worker across retired windows. */
internal class ForwardVoicePlayer : AutoCloseable {
    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var request: SourceRequest? = null
    private var closed = false
    var prepared by mutableStateOf(false); private set
    var playing by mutableStateOf(false); private set
    var loaded by mutableStateOf(false); private set
    var position by mutableIntStateOf(0); private set
    var duration by mutableIntStateOf(0); private set
    var error by mutableStateOf(""); private set
    var rate by mutableFloatStateOf(1f); private set
    var rateUnavailable by mutableStateOf(false); private set
    private var appliedRate = 1f
    private var sampledAtMs = 0L
    private var visible = true
    private var floatingEnd: (() -> Unit)? = null
    private var autoPlay = true
    private val timeout = Runnable { if (!prepared) fail() }
    private val tick = object : Runnable {
        override fun run() {
            val media = player ?: return
            if (!playing || !visible || !prepared) return
            try { samplePosition(media) }
            catch (_: RuntimeException) { fail(); return }
            main.postDelayed(this, POSITION_INTERVAL_MS)
        }
    }

    private fun samplePosition(media: MediaPlayer) {
        position = media.currentPosition.coerceIn(0, duration)
        sampledAtMs = SystemClock.uptimeMillis()
    }

    /** Draw-only interpolation between the existing player ticks; never touches MediaPlayer. */
    fun waveformPosition(nowMs: Long): Float {
        if (!playing) return position.toFloat()
        val elapsed = (nowMs - sampledAtMs).coerceIn(0L, POSITION_INTERVAL_MS)
        return (position + elapsed * appliedRate).coerceAtMost(duration.toFloat())
    }

    private inner class SourceRequest(descriptor: ParcelFileDescriptor) : Runnable, AutoCloseable {
        val active = AtomicBoolean(true)
        val source = AtomicReference<ParcelFileDescriptor?>(descriptor)
        val result = AtomicReference<MediaPlayer?>()
        override fun run() {
            val descriptor = source.getAndSet(null) ?: return
            var media: MediaPlayer? = null
            try {
                descriptor.use {
                    if (!active.get()) return
                    media = MediaPlayer()
                    media!!.setDataSource(it.fileDescriptor)
                }
                result.set(media)
                media = null
                if (!active.get() || !main.post { deliver() }) close()
            } catch (_: Exception) {
                runCatching { media?.release() }
                if (active.get()) main.post { if (request === this) fail() }
            }
        }
        private fun deliver() {
            val media = result.getAndSet(null) ?: return
            if (!active.get() || request !== this || closed) { runCatching { media.release() }; return }
            request = null
            player = media
            try {
                media.setOnPreparedListener {
                    if (player === it) {
                        main.removeCallbacks(timeout)
                        duration = it.duration.takeIf { value -> value > 0 } ?: duration
                        prepared = true
                        if (visible && autoPlay) start()
                    }
                }
                media.setOnCompletionListener {
                    if (player === it) {
                        val end = floatingEnd
                        if (end != null) end() else { pause(); seekTo(0) }
                    }
                }
                media.setOnErrorListener { value, _, _ -> if (player === value) fail(); true }
                media.prepareAsync()
            } catch (_: RuntimeException) { fail() }
        }
        override fun close() {
            active.set(false)
            SOURCES.remove(this)
            runCatching { source.getAndSet(null)?.close() }
            runCatching { result.getAndSet(null)?.release() }
        }
    }

    fun load(descriptor: ParcelFileDescriptor, knownDuration: Int, autoPlay: Boolean = true) {
        if (closed) { runCatching { descriptor.close() }; return }
        clear()
        this.autoPlay = autoPlay
        duration = knownDuration.coerceAtLeast(0)
        val next = SourceRequest(descriptor)
        request = next
        loaded = true
        try { SOURCES.execute(next); main.postDelayed(timeout, 10_000) }
        catch (_: RejectedExecutionException) { fail() }
    }
    private fun fail() {
        val end = floatingEnd
        clear()
        error = "预览播放失败，请重试"
        end?.invoke()
    }
    // The host interpolates the capsule locally. Stop panel ticks without touching playback.
    fun detach(onEnd: () -> Unit) {
        check(prepared && !closed && floatingEnd == null)
        if (playing) samplePosition(checkNotNull(player))
        main.removeCallbacks(tick)
        floatingEnd = onEnd
    }
    fun toggle() { if (playing) pause() else start() }
    fun selectRate(next: Float) {
        if (!prepared || RATES.none { it.first == next }) return
        rate = next
        rateUnavailable = false
        if (playing) player?.let { media ->
            applyRate(media)
            main.removeCallbacks(tick)
            tick.run()
        }
    }
    // On a prepared MediaPlayer, assigning non-zero speed also starts playback.
    private fun applyRate(media: MediaPlayer): Boolean {
        if (appliedRate == rate) return false
        return try {
            media.playbackParams = media.playbackParams.allowDefaults().setSpeed(rate)
            appliedRate = rate
            true
        } catch (_: RuntimeException) {
            rate = appliedRate
            rateUnavailable = true
            false
        }
    }
    private fun start() {
        if (!prepared || !visible || closed) return
        try {
            val media = player ?: return
            if (!applyRate(media)) media.start()
            sampledAtMs = SystemClock.uptimeMillis()
            playing = true; main.removeCallbacks(tick)
            if (floatingEnd == null) main.post(tick)
        }
        catch (_: RuntimeException) { fail() }
    }
    fun pause() {
        if (playing) try { player?.let { it.pause(); samplePosition(it) } }
        catch (_: RuntimeException) {
            // If the host is leaving the foreground, never leave an uncontrolled stream running.
            if (floatingEnd != null) { fail(); return }
        }
        playing = false
        main.removeCallbacks(tick)
    }
    fun visible(value: Boolean) { visible = value; if (!value) pause() }
    fun seekTo(value: Int) {
        if (!prepared) return
        try {
            position = value.coerceIn(0, duration)
            sampledAtMs = SystemClock.uptimeMillis()
            player?.seekTo(position)
        } catch (_: RuntimeException) { fail() }
    }
    fun clear() {
        floatingEnd = null
        main.removeCallbacksAndMessages(null)
        request?.close(); request = null
        val media = player
        player = null
        prepared = false; playing = false; loaded = false; position = 0; duration = 0; error = ""
        rate = 1f; appliedRate = 1f; rateUnavailable = false
        if (media != null) {
            runCatching { media.setOnPreparedListener(null) }
            runCatching { media.setOnCompletionListener(null) }
            runCatching { media.setOnErrorListener(null) }
            runCatching { media.release() }
        }
    }
    override fun close() { closed = true; visible = false; clear() }
    companion object {
        private const val POSITION_INTERVAL_MS = 250L
        val RATES = listOf(0.5f to "0.5×", 0.75f to "0.75×", 1f to "1.0×", 1.5f to "1.5×", 2f to "2.0×")
        private val SOURCES = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, ArrayBlockingQueue(1),
            { task -> Thread(task, "Nice-forward-voice") }, ThreadPoolExecutor.AbortPolicy()).apply {
            allowCoreThreadTimeOut(true)
        }
    }
}
