package com.nice.mm

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.FutureTask
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Window-owned callbacks/cache on one process-wide two-worker/32-slot queue, including retired windows. */
internal class ForwardAvatarLoader : AutoCloseable {
    private val main = Handler(Looper.getMainLooper())
    private val cache = object : LruCache<String, Bitmap>(2 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    @Volatile private var closed = false
    private val requests = linkedSetOf<Request>()

    private inner class Request(val url: String, callback: (Bitmap?) -> Unit) : AutoCloseable {
        val active = AtomicBoolean(true)
        val callback = AtomicReference<((Bitmap?) -> Unit)?>(callback)
        val task = FutureTask {
            val image = runCatching {
                ContactAvatarDecoder.load(url) { active.get() && !closed && !Thread.currentThread().isInterrupted }
            }.getOrNull()
            synchronized(requests) {
                if (active.get() && !closed && !main.post { deliver(image) }) close()
            }
        }
        fun deliver(image: Bitmap?) {
            if (closed || !active.compareAndSet(true, false)) return
            synchronized(requests) { requests.remove(this) }
            if (image != null) cache.put(url, image)
            callback.getAndSet(null)?.invoke(image)
        }
        override fun close() {
            active.set(false)
            callback.set(null)
            task.cancel(true)
            WORKERS.remove(task)
            synchronized(requests) { requests.remove(this) }
        }
    }

    fun load(url: String, callback: (Bitmap?) -> Unit): () -> Unit {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (closed || url.isBlank()) return {}
        cache.get(url)?.let { callback(it); return {} }
        val request = Request(url, callback)
        synchronized(requests) {
            if (closed || requests.size >= 34) { request.close(); return {} }
            requests.add(request)
        }
        try { WORKERS.execute(request.task) }
        catch (_: RejectedExecutionException) { request.close() }
        return request::close
    }

    override fun close() {
        val pending = synchronized(requests) {
            closed = true
            requests.toList().also { requests.clear() }
        }
        pending.forEach { it.close() }
        main.removeCallbacksAndMessages(null)
        cache.evictAll()
    }

    private companion object {
        // Running canceled requests keep their worker until the decoder actually exits.
        // Reopening a window cannot create more threads or bypass this shared queue.
        val WORKERS = ThreadPoolExecutor(2, 2, 10, TimeUnit.SECONDS, ArrayBlockingQueue(32),
            { task -> Thread(task, "Nice-forward-avatar") }, ThreadPoolExecutor.AbortPolicy()).apply {
            allowCoreThreadTimeOut(true)
        }
    }
}
