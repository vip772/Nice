package com.nice.mm.runtime.host.conversationanalysis

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** Feature-owned ten-entry bitmap cache; only expanded ranking rows request images. */
internal class AnalysisAvatarLoader(private val host: AnalysisHostApi) {
    private val cache = host.feature.cache<String, Bitmap>()
    private val order = LinkedHashSet<String>()

    fun load(id: String, active: () -> Boolean): Bitmap? {
        host.requireWorker()
        synchronized(order) {
            cache.get(id)?.let {
                return it
            }
        }
        if (!active()) return null
        val address = host.directory.avatarUrl(id)
        if (address.isBlank()) return null
        val url = URL(address)
        if (url.protocol !in listOf("http", "https")) return null
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 2000
            conn.readTimeout = 2000
            if (!active() || conn.responseCode != 200 || conn.contentLengthLong > MAX_BYTES)
                return null
            val bytes = ByteArrayOutputStream()
            val deadline = System.nanoTime() + 3_000_000_000L
            conn.inputStream.use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    if (
                        !active() ||
                            Thread.currentThread().isInterrupted ||
                            System.nanoTime() > deadline
                    )
                        return null
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (bytes.size() + read > MAX_BYTES) return null
                    bytes.write(buffer, 0, read)
                }
            }
            if (!active()) return null
            host.requireWorker()
            val data = bytes.toByteArray()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            if (bounds.outWidth !in 1..8192 || bounds.outHeight !in 1..8192) return null
            var sample = 1
            while (bounds.outWidth / sample > 96 || bounds.outHeight / sample > 96) sample *= 2
            val bitmap =
                BitmapFactory.decodeByteArray(
                    data,
                    0,
                    data.size,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                ) ?: return null
            if (!active()) {
                bitmap.recycle()
                return null
            }
            synchronized(order) {
                cache.get(id)?.let {
                    bitmap.recycle()
                    return it
                }
                while (order.size >= 10) {
                    val oldest = order.first()
                    cache.remove(oldest)
                    order.remove(oldest)
                }
                try {
                    cache.put(id, bitmap, bitmap.byteCount.toLong())
                    order.add(id)
                } catch (failure: Exception) {
                    bitmap.recycle()
                    throw failure
                }
            }
            return bitmap
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val MAX_BYTES = 1024 * 1024
    }
}
