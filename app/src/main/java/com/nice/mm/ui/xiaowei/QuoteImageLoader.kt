package com.nice.mm.ui.xiaowei

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import com.nice.mm.runtime.config.QuoteXiaoweiProtocol as P
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Activity ownership and the displayed Compose node each hold a reference. No bitmap copies. */
internal class QuotePreview internal constructor(val bitmap: Bitmap, private val freed: () -> Unit) : AutoCloseable {
    private val references = AtomicInteger(1)
    fun retain() { check(references.getAndIncrement() > 0) }
    override fun close() {
        val remaining = references.decrementAndGet()
        check(remaining >= 0)
        if (remaining == 0) {
            try { bitmap.recycle() } finally { freed() }
        }
    }
}

/**
 * One process-wide window owner, one decoder and one waiting job. A retired native decode
 * or still-displayed bitmap keeps ownership, so reopening cannot stack another memory peak.
 * Two <=8 MiB previews, two read-only fds; encoded image bytes are never copied into RAM.
 */
internal class QuoteImageLoader private constructor() : AutoCloseable {
    private val lock = Any()
    private val main = Handler(Looper.getMainLooper())
    private val requests = linkedSetOf<Request>()
    @Volatile private var closed = false
    private var submitted = 0
    private var livePreviews = 0

    /** Always consumes descriptor ownership, including refusal. Must be called on main. */
    fun load(descriptor: ParcelFileDescriptor, expectedBytes: Long, result: (QuotePreview?) -> Unit): Boolean {
        val request = synchronized(lock) {
            if (closed || submitted == 2 || expectedBytes !in 1..P.MAX_IMAGE_BYTES) null
            else Request(descriptor, expectedBytes, result).also { submitted++; requests.add(it) }
        }
        if (request == null) { closeFd(descriptor); return false }
        return try { workers.execute(request); true }
        catch (_: RejectedExecutionException) { request.cancel(); false }
    }

    private inner class Request(
        private var descriptor: ParcelFileDescriptor?,
        private val bytes: Long,
        private var completion: ((QuotePreview?) -> Unit)?,
    ) : Runnable {
        @Volatile private var cancelled = false
        private var running = false
        private var image: QuotePreview? = null
        private val delivery = Runnable { deliver() }

        override fun run() {
            val source = synchronized(lock) {
                if (cancelled) return
                running = true
                descriptor.also { descriptor = null }
            } ?: return
            val decoded = try { source.use { decode(it, bytes) { !closed && !cancelled } } }
            catch (_: Exception) { null }
            catch (_: OutOfMemoryError) { null }
            var discard: Bitmap? = null
            synchronized(lock) {
                if (closed || cancelled) {
                    // Keep this request counted until its unaccepted pixels have been recycled.
                    discard = decoded
                    completion = null
                } else {
                    if (decoded != null) {
                        livePreviews++
                        image = QuotePreview(decoded, ::previewFreed)
                    }
                    if (!main.postAtTime(delivery, this, SystemClock.uptimeMillis())) {
                        completion = null
                        image?.close(); image = null
                    }
                }
                releaseIfDone()
            }
            discard?.recycle()
            synchronized(lock) {
                running = false // The decoder, fd and unaccepted bitmap have actually exited.
                if (closed || cancelled || completion == null) requests.remove(this)
                releaseIfDone()
            }
        }

        private fun deliver() {
            val next: QuotePreview?
            val callback: ((QuotePreview?) -> Unit)?
            synchronized(lock) {
                next = image; image = null
                callback = if (closed || cancelled) null else completion
                completion = null
                if (!running) requests.remove(this)
                releaseIfDone()
            }
            if (callback == null) next?.close() else callback(next)
        }

        fun cancel() {
            var pendingFd: ParcelFileDescriptor? = null
            var pendingImage: QuotePreview? = null
            synchronized(lock) {
                cancelled = true
                completion = null
                main.removeCallbacksAndMessages(this)
                // A worker may have published its bitmap before reaching its exit tail.
                pendingImage = image; image = null
                if (!running) {
                    workers.remove(this)
                    pendingFd = descriptor; descriptor = null
                }
            }
            closeFd(pendingFd)
            pendingImage?.close()
            synchronized(lock) {
                if (!running) requests.remove(this)
                releaseIfDone()
            }
        }
    }

    private fun previewFreed() = synchronized(lock) { livePreviews--; releaseIfDone() }

    // Called under lock. Native work, pending deliveries and UI image references all count.
    private fun releaseIfDone() {
        if (closed && requests.isEmpty() && livePreviews == 0) synchronized(ownerLock) {
            if (current === this) current = null
        }
    }

    override fun close() {
        val pending = synchronized(lock) { closed = true; requests.toList() }
        pending.forEach { it.cancel() }
        synchronized(lock) { releaseIfDone() }
    }

    companion object {
        private const val PREVIEW_BYTES = 8 * 1024 * 1024
        private val ownerLock = Any()
        private var current: QuoteImageLoader? = null
        private val workers = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, ArrayBlockingQueue(1),
            { task -> Thread(task, "Nice-xiaowei-preview") }, ThreadPoolExecutor.AbortPolicy()).apply {
            allowCoreThreadTimeOut(true)
        }

        fun open(): QuoteImageLoader? = synchronized(ownerLock) {
            if (current != null) null else QuoteImageLoader().also { current = it }
        }

        private fun closeFd(source: ParcelFileDescriptor?) { try { source?.close() } catch (_: Exception) { } }

        private fun isReadOnly(source: ParcelFileDescriptor): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val flags = Os.fcntlInt(source.fileDescriptor, OsConstants.F_GETFL, 0)
                return flags and OsConstants.O_ACCMODE == OsConstants.O_RDONLY
            }
            // On API 27–29, the procfs link's owner bits describe the open fd. Do not follow it.
            val mode = Os.lstat("/proc/self/fd/${source.fd}").st_mode
            return OsConstants.S_ISLNK(mode) &&
                mode and (OsConstants.S_IRUSR or OsConstants.S_IWUSR) == OsConstants.S_IRUSR
        }

        private fun decode(source: ParcelFileDescriptor, expectedBytes: Long, active: () -> Boolean): Bitmap? {
            if (!active() || source.statSize != expectedBytes || expectedBytes !in 1..P.MAX_IMAGE_BYTES ||
                !isReadOnly(source)) return null
            val fd = source.fileDescriptor
            Os.lseek(fd, 0, OsConstants.SEEK_SET)
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true; inScaled = false }
            BitmapFactory.decodeFileDescriptor(fd, null, options)
            if (!active() || options.outWidth !in 1..P.MAX_SOURCE_EDGE || options.outHeight !in 1..P.MAX_SOURCE_EDGE ||
                options.outWidth.toLong() * options.outHeight > P.MAX_SOURCE_PIXELS) return null
            var sample = 1
            while (((options.outWidth.toLong() + sample - 1) / sample) *
                ((options.outHeight.toLong() + sample - 1) / sample) > P.MAX_PREVIEW_PIXELS) sample *= 2
            options.inSampleSize = sample
            options.inJustDecodeBounds = false
            options.inPreferredConfig = Bitmap.Config.ARGB_8888
            if (!active()) return null
            Os.lseek(fd, 0, OsConstants.SEEK_SET)
            val bitmap = BitmapFactory.decodeFileDescriptor(fd, null, options) ?: return null
            if (!active() || bitmap.width.toLong() * bitmap.height > P.MAX_PREVIEW_PIXELS || bitmap.allocationByteCount > PREVIEW_BYTES) {
                bitmap.recycle()
                return null
            }
            return bitmap
        }
    }
}
