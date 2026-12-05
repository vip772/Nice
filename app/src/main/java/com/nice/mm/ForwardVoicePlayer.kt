package com.nice.mm

import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
    private var visible = true
    private var autoPlay = true
    private val timeout = Runnable { if (!prepared) fail() }
    private val tick = object : Runnable {
        override fun run() {
            val media = player ?: return
            if (!playing || !visible || !prepared) return
            try { position = media.currentPosition.coerceIn(0, duration) }
            catch (_: RuntimeException) { fail(); return }
            main.postDelayed(this, 250)
        }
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
                media.setOnCompletionListener { if (player === it) { pause(); seekTo(0) } }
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
    private fun fail() { clear(); error = "预览播放失败，请重试" }
    fun toggle() { if (playing) pause() else start() }
    private fun start() {
        if (!prepared || !visible || closed || player == null) return
        try { player?.start(); playing = true; main.removeCallbacks(tick); main.post(tick) }
        catch (_: RuntimeException) { fail() }
    }
    fun pause() {
        if (playing) try { player?.pause() } catch (_: RuntimeException) { }
        playing = false
        main.removeCallbacks(tick)
    }
    fun visible(value: Boolean) { visible = value; if (!value) pause() }
    fun seekTo(value: Int) {
        if (!prepared) return
        try { position = value.coerceIn(0, duration); player?.seekTo(position) }
        catch (_: RuntimeException) { fail() }
    }
    fun clear() {
        main.removeCallbacksAndMessages(null)
        request?.close(); request = null
        val media = player
        player = null
        prepared = false; playing = false; loaded = false; position = 0; duration = 0; error = ""
        if (media != null) {
            runCatching { media.setOnPreparedListener(null) }
            runCatching { media.setOnCompletionListener(null) }
            runCatching { media.setOnErrorListener(null) }
            runCatching { media.release() }
        }
    }
    override fun close() { closed = true; visible = false; clear() }
    private companion object {
        val SOURCES = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, ArrayBlockingQueue(1),
            { task -> Thread(task, "Nice-forward-voice") }, ThreadPoolExecutor.AbortPolicy()).apply {
            allowCoreThreadTimeOut(true)
        }
    }
}
