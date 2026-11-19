package com.nice.mm.runtime.host.conversationanalysis

import android.os.Handler
import android.os.Looper
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject

/** Popup-owned network requests. Uses the feature task owner; no new thread pools. */
internal class AnalysisSettingsRequests(
    private val host: AnalysisHostApi,
    private val open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) : AutoCloseable {
    data class Config(val address: String, val path: String, val key: String)

    data class Result(val message: String, val models: List<String> = emptyList())

    private val executor = AnalysisExecutor(host.feature, 1)
    private val main = Handler(Looper.getMainLooper())
    private val connection = AtomicReference<HttpURLConnection?>()
    @Volatile private var closed = false
    private val revision = java.util.concurrent.atomic.AtomicLong()

    fun request(config: Config, models: Boolean, result: (Result) -> Unit) {
        val ticket = revision.incrementAndGet()
        try {
            executor.execute {
                val reply =
                    try {
                        perform(config, models, ticket)
                    } catch (_: Exception) {
                        Result("请求失败，请检查网络和接口配置。")
                    }
                if (current(ticket)) main.post { if (current(ticket)) result(reply) }
            }
        } catch (_: RejectedExecutionException) {
            if (current(ticket)) result(Result("上次请求仍在退出，请稍后重试。"))
        }
    }

    private fun perform(config: Config, models: Boolean, ticket: Long): Result {
        host.requireWorker()
        val base = URL(config.address.trim())
        require(
            base.protocol in listOf("http", "https") &&
                base.host.isNotBlank() &&
                base.userInfo == null &&
                base.query == null &&
                base.ref == null
        )
        require(config.key.length <= 4096 && config.key.none { it.isISOControl() })
        val path = if (models) "models" else config.path.ifBlank { "/chat/completions" }
        require(config.address.length <= 2048 && config.path.length <= 512)
        val conn = open(URL(base.toExternalForm().trimEnd('/') + "/" + path.trimStart('/')))
        connection.set(conn)
        try {
            check(current(ticket))
            conn.instanceFollowRedirects = false
            conn.useCaches = false
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.requestMethod = if (models) "GET" else "POST"
            conn.setRequestProperty("Authorization", "Bearer ${config.key.trim()}")
            conn.setRequestProperty("Accept", "application/json")
            if (!models) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(byteArrayOf(123, 125)) }
            }
            val code = conn.responseCode
            if (!models)
                return Result(
                    if (code in 200..499) "连接可达（HTTP $code）；不代表鉴权或模型调用成功。"
                    else "连接测试失败（HTTP $code）。"
                )
            if (code !in 200..299) return Result("获取模型失败（HTTP $code）。")
            require(conn.contentLengthLong <= MAX_BYTES)
            val bytes = ByteArrayOutputStream()
            val deadline = System.nanoTime() + 20_000_000_000L
            conn.inputStream.use { stream ->
                val buffer = ByteArray(8192)
                while (true) {
                    check(current(ticket) && System.nanoTime() < deadline)
                    val read = stream.read(buffer)
                    if (read < 0) break
                    require(bytes.size() + read <= MAX_BYTES)
                    bytes.write(buffer, 0, read)
                }
            }
            val raw = bytes.toString("UTF-8")
            var depth = 0
            var quoted = false
            var escaped = false
            for (char in raw) {
                if (quoted) {
                    if (escaped) escaped = false
                    else if (char == '\\') escaped = true else if (char == '"') quoted = false
                } else
                    when (char) {
                        '"' -> quoted = true
                        '{',
                        '[' -> {
                            depth++
                            require(depth <= 32)
                        }
                        '}',
                        ']' -> depth--
                    }
            }
            val data = JSONObject(raw).optJSONArray("data") ?: return Result("模型列表格式无效，需要 data 数组。")
            require(data.length() <= 256)
            val names = linkedSetOf<String>()
            for (index in 0 until data.length()) {
                val name = (data.optJSONObject(index)?.opt("id") as? String)?.trim().orEmpty()
                if (name.isNotBlank() && name.length <= 512 && name.none { it.isISOControl() })
                    names.add(name)
            }
            return Result(
                if (names.isEmpty()) "未获取到模型，可手动填写。" else "已获取 ${names.size} 个模型。",
                names.toList(),
            )
        } finally {
            connection.compareAndSet(conn, null)
            conn.disconnect()
        }
    }

    fun cancel() {
        revision.incrementAndGet()
        connection.getAndSet(null)?.let { conn ->
            try {
                host.feature.submit { runCatching { conn.disconnect() } }
            } catch (_: RejectedExecutionException) {
                /* Existing request owns final disconnect. */
            }
        }
    }

    private fun current(ticket: Long) = !closed && host.isActive() && revision.get() == ticket

    override fun close() {
        closed = true
        cancel()
        executor.close()
        main.removeCallbacksAndMessages(null)
    }

    companion object {
        private const val MAX_BYTES = 512 * 1024
    }
}
