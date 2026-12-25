package com.nice.mm.runtime.host.voice

import com.nice.mm.core.feature.VoicePanelSettings
import com.nice.mm.core.feature.VoicePreviewSettings
import com.nice.mm.runtime.host.home.QQMusicClient
import com.nice.mm.runtime.host.home.QQMusicSong
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicReference

/** One panel worker, one active request. No dependency on the homepage player or its switch. */
internal class VoicePanelMusic(private val current: () -> Boolean) {
    private val connection = AtomicReference<HttpURLConnection?>()
    private val client = QQMusicClient(::requestText)

    fun search(keyword: String): List<QQMusicSong> = client.searchMany(keyword, VoicePanelSettings.MAX_SONGS)
        ?: throw VoiceLibrary.Problem("歌曲搜索失败，请检查网络")

    fun resolve(song: QQMusicSong): String {
        val url = client.resolve(song) ?: throw VoiceLibrary.Problem("歌曲暂无可用音频")
        if (!validUrl(url)) throw VoiceLibrary.Problem("歌曲播放地址不可用")
        return url
    }

    fun download(song: QQMusicSong, target: File, high: Boolean) {
        if (high) {
            val preferred = client.resolveHigh(song, VoicePreviewSettings.MAX_AUDIO_BYTES)
            if (preferred != null) {
                if (download(preferred, target) && (song.highBytes <= 0L || target.length() == song.highBytes) &&
                    VoicePlaybackAudio.rawMp3(target)) return
                // A partial download must not coexist with the fallback, even after cancellation.
                check(!target.exists() || target.delete())
            }
            check(current() && !Thread.currentThread().isInterrupted && clean())
        }
        if (!download(resolve(song), target)) throw VoiceLibrary.Problem("歌曲下载失败、文件不完整或超过 10 MiB")
    }

    fun cancel() { connection.get()?.let(::finish) }
    fun clean() = connection.get() == null

    private fun requestText(url: String, body: String?, headers: Map<String, String>): String? {
        if (!current()) return null
        val connection = open(url) ?: return null
        return try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.instanceFollowRedirects = false
            headers.forEach { (key, value) -> connection.setRequestProperty(key, value) }
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                if (connection.contentLengthLong > MAX_TEXT_CHARS * 4L) return null
                val output = StringBuilder()
                val buffer = CharArray(16 * 1024)
                while (true) {
                    if (!current() || Thread.currentThread().isInterrupted) return null
                    val count = reader.read(buffer)
                    if (count < 0) break
                    output.append(buffer, 0, count)
                    if (output.length > MAX_TEXT_CHARS) return null
                }
                output.toString()
            }
        } catch (_: Exception) {
            null
        } finally {
            finish(connection)
        }
    }

    private fun download(source: String, target: File): Boolean {
        var address = runCatching { URL(source) }.getOrNull() ?: return false
        repeat(MAX_REDIRECTS + 1) {
            if (!current() || Thread.currentThread().isInterrupted || !validUrl(address.toString())) return false
            val connection = open(address.toString()) ?: return false
            try {
                connection.connectTimeout = 8_000
                connection.readTimeout = 8_000
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("User-Agent", "MicroMessenger Client")
                connection.setRequestProperty("Referer", "https://y.qq.com/")
                val status = connection.responseCode
                if (status in 300..399) {
                    val location = connection.getHeaderField("Location") ?: return false
                    val next = runCatching { URL(address, location) }.getOrNull() ?: return false
                    if (address.protocol == "https" && next.protocol != "https") return false
                    address = next
                    return@repeat
                }
                val length = connection.contentLengthLong
                if (status != HttpURLConnection.HTTP_OK || length > VoicePreviewSettings.MAX_AUDIO_BYTES) return false
                var size = 0L
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    connection.inputStream.use { input ->
                        while (true) {
                            if (!current() || Thread.currentThread().isInterrupted) return false
                            val count = input.read(buffer)
                            if (count < 0) break
                            size += count
                            if (size > VoicePreviewSettings.MAX_AUDIO_BYTES) return false
                            output.write(buffer, 0, count)
                        }
                    }
                }
                return size > 0L && (length < 0 || size == length) && current()
            } catch (_: Exception) {
                return false
            } finally {
                finish(connection)
            }
        }
        return false
    }

    private fun open(address: String): HttpURLConnection? {
        if (!current() || Thread.currentThread().isInterrupted || !validUrl(address)) return null
        // Requests are serial. A failed disconnect must stay reachable for cleanup,
        // even if the client immediately tries its fallback endpoint.
        if (connection.get() != null) return null
        val request = URL(address).openConnection() as HttpURLConnection
        connection.set(request)
        if (current()) return request
        finish(request)
        return null
    }

    private fun finish(request: HttpURLConnection) {
        request.disconnect()
        connection.compareAndSet(request, null)
    }

    private fun validUrl(address: String): Boolean = try {
        val url = URL(address)
        (url.protocol == "https" || url.protocol == "http") && url.userInfo == null && url.host.isNotBlank()
    } catch (_: java.net.MalformedURLException) { false }

    private companion object {
        const val MAX_TEXT_CHARS = 256 * 1024
        const val MAX_REDIRECTS = 3
    }
}
