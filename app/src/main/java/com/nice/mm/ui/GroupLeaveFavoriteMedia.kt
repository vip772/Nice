package com.nice.mm.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.ResultReceiver
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.FrameLayout
import android.widget.MediaController
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import com.nice.mm.SettingsModel
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.core.lifecycle.SharedTasks
import com.nice.mm.core.lifecycle.TaskOwner
import com.nice.mm.runtime.config.GroupLeaveFavoritesProtocol as F
import com.nice.mm.runtime.config.ReceiverTransport
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Future
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Settings owns this pool separately from the host monitor and its reply workers. */
internal class MonitorFavoriteMediaLoader private constructor(private val model: SettingsModel, private val account: String) : AutoCloseable {
    companion object {
        private const val TASK = "settings.group_leave.media"
        private const val THUMB = "$TASK.thumbnails"
        private const val PREVIEW = "$TASK.preview"
        private const val DECODE = "$TASK.decode"
        private const val METADATA = "$TASK.metadata"
        private const val MAX_REQUESTS = 24
        private const val THUMB_DIMENSION = 320
        private const val PREVIEW_DIMENSION = 2048
        private val tasks = SharedTasks(1, mapOf(TASK to MAX_REQUESTS.toLong()))
        // Admission weights, not measurements of Android's codec or graphics allocations.
        private val memory = ResourceBudget(mapOf(THUMB to 8L * 1024 * 1024,
            PREVIEW to 16L * 1024 * 1024, DECODE to 1024L * 1024, METADATA to 64L * 1024))
        private val previous = AtomicReference<MonitorFavoriteMediaLoader?>()
        @Synchronized fun create(model: SettingsModel, account: String): MonitorFavoriteMediaLoader {
            val old = previous.get()
            if (old != null) {
                if (!old.closed.get()) throw RejectedExecutionException("Favorite media session active")
                old.close()
                if (!old.finished()) throw RejectedExecutionException("Favorite media cleanup pending")
            }
            return MonitorFavoriteMediaLoader(model, account).also { previous.set(it) }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val closed = AtomicBoolean()
    private val cleanupReported = AtomicBoolean()
    private val owner: TaskOwner = tasks.open(TASK, MAX_REQUESTS) { }
    private var metadata: AutoCloseable? = null
    private val requests = HashSet<Request>()
    private val assets = Collections.newSetFromMap(IdentityHashMap<Asset, Boolean>())

    init {
        try { metadata = memory.reserve(METADATA, 64L * 1024) }
        catch (failure: RuntimeException) { owner.close(); throw failure }
    }

    internal sealed class Asset(private val loader: MonitorFavoriteMediaLoader, private val lease: AutoCloseable) : AutoCloseable {
        private var closing = false
        private var released = false
        private var users = 0
        private val cleanup = Collections.newSetFromMap(IdentityHashMap<AutoCloseable, Boolean>())
        internal open fun releaseContent() { }
        internal fun hold(owner: AutoCloseable? = null): AutoCloseable {
            synchronized(this) {
                check(!closing && !released)
                users++
                if (owner != null) cleanup.add(owner)
            }
            val active = AtomicBoolean(true)
            return AutoCloseable {
                if (active.compareAndSet(true, false)) {
                    val finish = synchronized(this) {
                        if (owner != null) cleanup.remove(owner)
                        users--; closing && users == 0
                    }
                    if (finish) close()
                }
            }
        }
        final override fun close() {
            val pending = synchronized(this) {
                closing = true
                if (released) return
                cleanup.toList()
            }
            pending.forEach { try { it.close() } catch (_: Exception) { loader.reportCleanup() } }
            synchronized(this) {
                if (released || users != 0) return
                releaseContent()
                lease.close()
                released = true
            }
            synchronized(loader) { loader.assets.remove(this) }
            loader.releaseMetadata()
        }
    }
    internal class Picture(loader: MonitorFavoriteMediaLoader, lease: AutoCloseable, val bitmap: Bitmap) : Asset(loader, lease)
    internal class Video(loader: MonitorFavoriteMediaLoader, lease: AutoCloseable, val descriptor: ParcelFileDescriptor) : Asset(loader, lease) {
        override fun releaseContent() { descriptor.close() }
    }

    private fun <T : Asset> retain(asset: T): T {
        synchronized(this) {
            if (!closed.get()) { assets.add(asset); return asset }
        }
        asset.close()
        throw CancellationException()
    }

    internal inner class Request : AutoCloseable {
        val active = AtomicBoolean(true)
        var future: Future<*>? = null
        var publication: Runnable? = null
        var pending: Asset? = null
        override fun close() {
            active.set(false)
            val queued: Runnable?
            val result: Asset?
            synchronized(this) {
                queued = publication; publication = null
                result = pending; pending = null
            }
            if (queued != null) main.removeCallbacks(queued)
            try { result?.close() } catch (_: Exception) { reportCleanup() }
            future?.cancel(true)
            synchronized(this@MonitorFavoriteMediaLoader) { requests.remove(this) }
            releaseMetadata()
        }
    }

    fun load(id: String, type: Int, preview: Boolean, done: (Asset?, Boolean) -> Unit): AutoCloseable {
        val request = Request()
        synchronized(this) {
            if (closed.get() || requests.size >= MAX_REQUESTS) {
                done(null, true)
                return AutoCloseable { }
            }
            requests.add(request)
        }
        try {
            request.future = owner.submit({
                var result: Asset? = null
                var failed = false
                try {
                    if (!request.active.get() || closed.get()) return@submit
                    result = open(id, type, preview, request)
                } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
                catch (_: CancellationException) { }
                catch (_: Exception) { failed = true }
                synchronized(request) {
                    if (!request.active.get() || closed.get()) { result?.close(); return@submit }
                    request.pending = result
                    val publication = Runnable {
                        val value: Asset?
                        synchronized(request) {
                            request.publication = null
                            value = request.pending; request.pending = null
                        }
                        if (request.active.get() && !closed.get()) done(value, failed)
                        else value?.close()
                        synchronized(this) { requests.remove(request) }
                        releaseMetadata()
                    }
                    request.publication = publication
                    if (!main.post(publication)) request.close()
                }
            }, { releaseMetadata() })
        } catch (_: RejectedExecutionException) {
            request.close()
            done(null, true)
        }
        return request
    }

    private fun open(id: String, type: Int, preview: Boolean, request: Request): Asset {
        var descriptor: ParcelFileDescriptor? = requestDescriptor(id, type, request)
        try {
            if (!request.active.get() || closed.get()) throw CancellationException()
            if (preview && type == 4) {
                val lease = memory.reserve(PREVIEW, 8L * 1024 * 1024)
                val result = retain(Video(this, lease, descriptor!!))
                descriptor = null
                return result
            }
            val dimension = if (preview) PREVIEW_DIMENSION else THUMB_DIMENSION
            val bytes = dimension.toLong() * dimension * 4
            val lease = memory.reserve(if (preview) PREVIEW else THUMB, bytes)
            try {
                val bitmap = memory.reserve(DECODE, 1024L * 1024).use {
                    if (type == 4) videoThumbnail(descriptor!!, dimension)
                    else image(descriptor!!, dimension)
                }
                if (!request.active.get() || closed.get()) throw CancellationException()
                return retain(Picture(this, lease, bitmap))
            } catch (failure: Throwable) { lease.close(); throw failure }
        } finally { descriptor?.close() }
    }

    @Suppress("DEPRECATION")
    private fun requestDescriptor(id: String, type: Int, request: Request): ParcelFileDescriptor {
        val latch = CountDownLatch(1)
        val lock = Any()
        var accepting = true
        var received: ParcelFileDescriptor? = null
        val receiver = object : ResultReceiver(null) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                data?.classLoader = ParcelFileDescriptor::class.java.classLoader
                val descriptor = data?.getParcelable<ParcelFileDescriptor>("descriptor")
                synchronized(lock) {
                    if (accepting && request.active.get() && !closed.get() && code == F.OK && data != null
                        && data.getInt("version") == F.VERSION && data.getString("account") == account
                        && data.getString("id") == id && data.getInt("type") == type && descriptor != null) {
                        received = descriptor
                    } else descriptor?.close()
                    accepting = false
                    latch.countDown()
                }
            }
        }
        val data = Bundle().apply {
            putInt("version", F.VERSION); putString("action", "openMedia")
            putString("account", account); putString("id", id); putInt("type", type)
            putParcelable("reply", ReceiverTransport.remote(receiver))
        }
        try {
            if (!model.requestGroupLeaveFavorites(data) || !latch.await(15, TimeUnit.SECONDS))
                throw IllegalStateException("Favorite media unavailable")
            synchronized(lock) {
                if (!request.active.get() || closed.get()) throw CancellationException()
                val result = received ?: throw IllegalStateException("Favorite media unavailable")
                received = null
                return result
            }
        } finally {
            synchronized(lock) { accepting = false; received?.close(); received = null }
        }
    }

    private fun image(descriptor: ParcelFileDescriptor, dimension: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFileDescriptor(descriptor.fileDescriptor, null, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0)
        var sample = 1
        while ((bounds.outWidth.toLong() + sample - 1) / sample > dimension
            || (bounds.outHeight.toLong() + sample - 1) / sample > dimension) sample *= 2
        return BitmapFactory.decodeFileDescriptor(descriptor.fileDescriptor, null, BitmapFactory.Options().apply {
            inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888
        })?.also { require(it.width <= dimension && it.height <= dimension && it.allocationByteCount <= dimension * dimension * 4) }
            ?: throw IllegalStateException("Favorite image unavailable")
    }

    private fun videoThumbnail(descriptor: ParcelFileDescriptor, dimension: Int): Bitmap {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(descriptor.fileDescriptor)
            return retriever.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, dimension, dimension)
                ?.also { require(it.width <= dimension && it.height <= dimension && it.allocationByteCount <= dimension * dimension * 4) }
                ?: throw IllegalStateException("Favorite video thumbnail unavailable")
        } finally { retriever.release() }
    }

    override fun close() {
        closed.set(true)
        val pending: List<Request>
        val retained: List<Asset>
        synchronized(this) { pending = requests.toList(); retained = assets.toList() }
        pending.forEach { try { it.close() } catch (_: Exception) { reportCleanup() } }
        owner.close()
        retained.forEach { try { it.close() } catch (_: Exception) { reportCleanup() } }
        releaseMetadata()
    }

    private fun reportCleanup() {
        if (cleanupReported.compareAndSet(false, true)) android.util.Log.e("Nice", "group_leave.media.cleanup")
    }
    @Synchronized private fun finished(): Boolean = metadata == null
    @Synchronized private fun releaseMetadata() {
        if (!closed.get() || owner.size() != 0 || requests.isNotEmpty() || assets.isNotEmpty()) return
        metadata?.close(); metadata = null
        previous.compareAndSet(this, null)
    }
}

@Composable
internal fun rememberMonitorFavoriteMedia(model: SettingsModel, account: String, refresh: Int = 0): MonitorFavoriteMediaLoader? {
    val retained = remember(model, account) { arrayOfNulls<MonitorFavoriteMediaLoader>(1) }
    val media = remember(model, account, refresh) {
        retained[0] ?: if (account.isBlank()) null else try {
            MonitorFavoriteMediaLoader.create(model, account).also { retained[0] = it }
        } catch (_: RejectedExecutionException) { null }
    }
    DisposableEffect(media) { onDispose { media?.close() } }
    return media
}

/** The descriptor crosses Binder; WeChat's private paths stay in its process. */
@Composable
internal fun MonitorFavoriteMedia(media: MonitorFavoriteMediaLoader?, id: String, type: Int, enabled: Boolean) {
    if (type != 2 && type != 4) return
    var thumbnail by remember(media, id) { mutableStateOf<MonitorFavoriteMediaLoader.Picture?>(null) }
    var preview by remember(media, id) { mutableStateOf(false) }
    DisposableEffect(media, id, type) {
        val request = media?.load(id, type, false) { asset, _ -> thumbnail = asset as? MonitorFavoriteMediaLoader.Picture }
        onDispose { request?.close(); thumbnail?.close(); thumbnail = null }
    }
    Box(Modifier.padding(end = 8.dp).size(52.dp).clickable(enabled = enabled && media != null) { preview = true },
        contentAlignment = Alignment.Center) {
        val image = thumbnail
        if (image != null) Image(image.bitmap.asImageBitmap(), if (type == 4) "预览视频" else "预览图片",
            modifier = Modifier.size(52.dp), contentScale = ContentScale.Crop)
        else Text(if (type == 4) "视频" else "图片", style = MaterialTheme.typography.labelMedium)
        if (image != null && type == 4) Text("▶", color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
    if (preview && media != null) MonitorFavoritePreview(media, id, type) { preview = false }
}

@Composable
private fun MonitorFavoritePreview(media: MonitorFavoriteMediaLoader, id: String, type: Int, dismiss: () -> Unit) {
    var asset by remember(media, id) { mutableStateOf<MonitorFavoriteMediaLoader.Asset?>(null) }
    var failed by remember(media, id) { mutableStateOf(false) }
    DisposableEffect(media, id, type) {
        val request = media.load(id, type, true) { value, error -> asset = value; failed = error || value == null }
        onDispose { request.close(); asset?.close(); asset = null }
    }
    val height = (LocalConfiguration.current.screenHeightDp * 0.62f).coerceIn(120f, 560f).dp
    Dialog(onDismissRequest = dismiss) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (type == 4) "视频预览" else "图片预览", style = MaterialTheme.typography.titleLarge)
                when (val current = asset) {
                    is MonitorFavoriteMediaLoader.Picture -> Image(current.bitmap.asImageBitmap(), "图片预览",
                        Modifier.fillMaxWidth().heightIn(min = 120.dp, max = height), contentScale = ContentScale.Fit)
                    is MonitorFavoriteMediaLoader.Video -> MonitorFavoriteVideo(current, Modifier.fillMaxWidth().height(height)) { failed = true }
                    null -> if (!failed) CircularProgressIndicator(Modifier.size(32.dp))
                }
                if (failed) Text("此收藏暂时无法预览，请确认媒体已在微信中保存到本地。", color = MaterialTheme.colorScheme.error)
                TextButton(onClick = dismiss, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("关闭") }
            }
        }
    }
}

@Composable
private fun MonitorFavoriteVideo(asset: MonitorFavoriteMediaLoader.Video, modifier: Modifier, error: () -> Unit) {
    var view by remember(asset) { mutableStateOf<MonitorFavoriteVideoView?>(null) }
    AndroidView(factory = { context -> MonitorFavoriteVideoView(context, asset, error).also { view = it } }, modifier = modifier)
    DisposableEffect(asset) { onDispose { view?.close(); view = null } }
}

private class MonitorFavoriteVideoView(context: Context, private val asset: MonitorFavoriteMediaLoader.Video,
    private val error: () -> Unit) : FrameLayout(context), SurfaceHolder.Callback, MediaController.MediaPlayerControl, AutoCloseable {
    private val retained = asset.hold(this)
    private val surface = SurfaceView(context)
    private val controller = MediaController(context)
    private var player: MediaPlayer? = null
    private var prepared = false
    private var disposed = false
    init {
        addView(surface, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        surface.holder.addCallback(this)
        controller.setMediaPlayer(this); controller.setAnchorView(this)
        surface.setOnClickListener { if (prepared) controller.show() }
    }
    override fun surfaceCreated(holder: SurfaceHolder) {
        if (disposed || player != null) return
        val current = MediaPlayer()
        player = current
        try {
            current.setDisplay(holder)
            current.setDataSource(asset.descriptor.fileDescriptor)
            current.setOnPreparedListener { if (!disposed && player === it) { prepared = true; it.start(); controller.show() } }
            current.setOnErrorListener { _, _, _ -> prepared = false; error(); true }
            current.prepareAsync()
        } catch (_: Exception) { releasePlayer(); error() }
    }
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) { }
    override fun surfaceDestroyed(holder: SurfaceHolder) { releasePlayer() }
    private fun releasePlayer() {
        controller.hide(); prepared = false
        val current = player
        current?.setOnPreparedListener(null); current?.setOnErrorListener(null)
        current?.release()
        player = null
    }
    override fun close() {
        disposed = true
        surface.holder.removeCallback(this)
        releasePlayer()
        retained.close()
    }
    override fun start() { if (prepared) player?.start() }
    override fun pause() { if (prepared) player?.pause() }
    override fun getDuration(): Int = if (prepared) player?.duration ?: 0 else 0
    override fun getCurrentPosition(): Int = if (prepared) player?.currentPosition ?: 0 else 0
    override fun seekTo(position: Int) { if (prepared) player?.seekTo(position) }
    override fun isPlaying(): Boolean = prepared && player?.isPlaying == true
    override fun getBufferPercentage(): Int = 100
    override fun canPause(): Boolean = true
    override fun canSeekBackward(): Boolean = true
    override fun canSeekForward(): Boolean = true
    override fun getAudioSessionId(): Int = player?.audioSessionId ?: 0
}
