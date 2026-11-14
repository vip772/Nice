package com.nice.mm.runtime.host.forward

import com.nice.mm.runtime.host.HostEnvironment
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/** One explicit worker download, finite time/size/redirect limits; close disconnects the request. */
internal class ForwardDownloads(private val host: ForwardHost) : AutoCloseable {
    private var current: HttpURLConnection? = null
    private var closed = false
    fun copy(source: String, file: File, maximum: Long, canceled: AtomicBoolean): Boolean {
        HostEnvironment.requireWorker()
        var url = URL(source)
        repeat(4) {
            if (url.protocol !in listOf("http", "https") || url.userInfo != null || url.host.isBlank()) return false
            val connection = url.openConnection() as HttpURLConnection
            synchronized(this) {
                if (closed || canceled.get() || !host.sameAccount()) { connection.disconnect(); return false }
                check(current == null) { "Forward download busy" }
                current = connection
            }
            try {
                connection.connectTimeout = 10000
                connection.readTimeout = 15000
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("User-Agent", "MicroMessenger Client")
                val status = connection.responseCode
                if (status in 300..399) {
                    val location = connection.getHeaderField("Location") ?: return false
                    val next = URL(url, location)
                    if (url.protocol == "https" && next.protocol != "https") return false
                    url = next
                } else {
                    if (status !in 200..299 || connection.contentLengthLong > maximum) return false
                    var length = 0L
                    val deadline = android.os.SystemClock.elapsedRealtime() + 90000L
                    connection.inputStream.use { input -> file.outputStream().use { output ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            if (closed || canceled.get() || !host.sameAccount() || Thread.currentThread().isInterrupted || android.os.SystemClock.elapsedRealtime() > deadline) return false
                            val count = input.read(buffer)
                            if (count < 0) break
                            length += count
                            if (length > maximum) return false
                            output.write(buffer, 0, count)
                        }
                    } }
                    return length > 0
                }
            } catch (failure: java.io.IOException) { if (!closed && !canceled.get()) host.context.report(failure); return false }
            finally {
                connection.disconnect()
                synchronized(this) { if (current === connection) current = null }
            }
        }
        return false
    }
    override fun close() { val active = synchronized(this) { closed = true; current }; active?.disconnect() }
}
