package com.nice.mm

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI

/** Bounded worker-only image fetch; no disk cache and no redirects. */
internal object ContactAvatarDecoder {
    fun load(url: String, active: () -> Boolean): Bitmap? {
        if (!active() || url.length > 4096) return null
        val uri = URI(url)
        if (uri.scheme != "https" || uri.host.isNullOrBlank()) return null
        val connection = uri.toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 2000
        connection.readTimeout = 2000
        connection.instanceFollowRedirects = false
        try {
            if (!active() || connection.responseCode != 200 || connection.contentLengthLong > 1048576) return null
            val deadline = SystemClock.elapsedRealtime() + 3000
            val bytes = connection.inputStream.use { input ->
                ByteArrayOutputStream().use { output ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (!active() || output.size() + count > 1048576 || SystemClock.elapsedRealtime() > deadline) return null
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
            }
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            if (options.outWidth !in 1..8192 || options.outHeight !in 1..8192) return null
            options.inSampleSize = 1
            while (options.outWidth / options.inSampleSize > 128 || options.outHeight / options.inSampleSize > 128) options.inSampleSize *= 2
            options.inJustDecodeBounds = false
            return if (active()) BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) else null
        } finally { connection.disconnect() }
    }
}
