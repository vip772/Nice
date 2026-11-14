package com.nice.mm.runtime.host.forward

import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.SharedTasks
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/** Two worker requests across generations, finite redirects, time and bytes. */
internal class ForwardDownloads(private val host: ForwardHost) : DeferredCleanup {
    private class Request(val connection: HttpURLConnection, val canceled: AtomicBoolean) {
        val disconnecting = AtomicBoolean()
    }
    private val connections = HashMap<HttpURLConnection, Request>()
    private val aborts = ABORTS.open("forward-http-${java.util.UUID.randomUUID()}", 2, host.context::report)
    @Volatile private var closed = false
    init { host.context.own(this) }
    fun copy(source: String, file: File, maximum: Long, canceled: AtomicBoolean): Boolean {
        HostEnvironment.requireWorker()
        val permit = REQUESTS.reserve(host.context.id(), 1)
        try {
            val deadline = android.os.SystemClock.elapsedRealtime() + 60_000L
            var url = URL(source)
            repeat(4) {
                if (stopped(canceled, deadline) || url.protocol !in listOf("http", "https") || url.userInfo != null || url.host.isBlank()) return false
                val connection = url.openConnection() as HttpURLConnection
                synchronized(this) {
                    if (closed || canceled.get()) { connection.disconnect(); return false }
                    connections[connection] = Request(connection, canceled)
                }
                try {
                    connection.connectTimeout = 8000
                    connection.readTimeout = 8000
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
                        connection.inputStream.use { input -> file.outputStream().use { output ->
                            val buffer = ByteArray(32 * 1024)
                            while (true) {
                                if (stopped(canceled, deadline)) return false
                                val count = input.read(buffer)
                                if (count < 0) break
                                length += count
                                if (length > maximum) return false
                                output.write(buffer, 0, count)
                            }
                        } }
                        return length > 0 && !stopped(canceled, deadline)
                    }
                } catch (failure: java.io.IOException) {
                    if (!closed && !canceled.get()) host.context.report(failure)
                    return false
                } finally {
                    connection.disconnect()
                    synchronized(this) { connections.remove(connection) }
                }
            }
            return false
        } finally { permit.close() }
    }
    private fun stopped(canceled: AtomicBoolean, deadline: Long) = closed || canceled.get() || !host.sameAccount() ||
        Thread.currentThread().isInterrupted || android.os.SystemClock.elapsedRealtime() >= deadline
    fun cancel(canceled: AtomicBoolean) {
        val active = synchronized(this) { connections.values.filter { it.canceled === canceled }.toList() }
        active.forEach(::disconnect)
    }
    override fun close() {
        val active = synchronized(this) { closed = true; connections.values.toList() }
        active.forEach(::disconnect)
    }
    private fun disconnect(request: Request) {
        if (!request.disconnecting.compareAndSet(false, true)) return
        try {
            aborts.submit {
                try { request.connection.disconnect() }
                catch (failure: Throwable) { host.context.report(failure) }
                finally { request.disconnecting.set(false) }
            }
        } catch (failure: Throwable) {
            request.disconnecting.set(false)
            host.context.report(failure)
        }
    }
    override fun cleanupComplete(): Boolean {
        if (!closed || synchronized(this) { connections.isNotEmpty() } || aborts.size() != 0) return false
        aborts.close()
        return true
    }
    private companion object {
        val REQUESTS = ResourceBudget(2, 2, 1)
        val ABORTS = SharedTasks(1, 2, 4)
    }
}
