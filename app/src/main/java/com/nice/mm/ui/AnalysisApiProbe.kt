package com.nice.mm.ui

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.FutureTask
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject

/**
 * Page-owned only: one request worker/one queued request and one disconnect worker/one slot.
 * Cancellation keeps the running worker occupied until it really exits. No runtime hooks or logs.
 * [dispatch] must deliver on the UI thread; queued deliveries lose their callback on cancel/close.
 */
internal class AnalysisApiProbe(
    private val dispatch: (() -> Unit) -> Unit,
    private val open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) : AutoCloseable {
    data class Config(val address: String, val path: String, val key: String)

    data class Result(
        val success: Boolean,
        val message: String,
        val models: List<String> = emptyList(),
    )

    private class Request(callback: (Result) -> Unit) {
        val callback = AtomicReference<((Result) -> Unit)?>(callback)
        val connection = AtomicReference<HttpURLConnection?>()
        @Volatile var cancelled = false
        lateinit var task: FutureTask<Unit>
    }

    private val lock = Any()
    private var closed = false
    private var current: Request? = null
    private val disconnects = AtomicInteger()
    private val worker = executor("Nice-analysis-probe")
    private val cleanup = executor("Nice-analysis-disconnect")

    fun testConnection(config: Config, callback: (Result) -> Unit): Boolean =
        submit(config, false, callback)

    fun fetchModels(config: Config, callback: (Result) -> Unit): Boolean =
        submit(config, true, callback)

    private fun submit(config: Config, models: Boolean, callback: (Result) -> Unit): Boolean =
        synchronized(lock) {
            if (closed) return@synchronized false
            detachLocked()
            // A slow disconnect must not be bypassed by repeatedly switching profiles.
            if (disconnects.get() != 0) return@synchronized false
            val request = Request(callback)
            request.task =
                FutureTask(
                    {
                        if (active(request)) {
                            val result =
                                try {
                                    perform(request, config, models)
                                } catch (_: SocketTimeoutException) {
                                    Result(false, "请求超时，请检查接口后重试。")
                                } catch (_: ResponseLimit) {
                                    Result(false, "接口响应超过上限（512 KiB / 256 个模型）。")
                                } catch (_: IllegalArgumentException) {
                                    Result(false, "请检查 API 地址、路径和密钥格式。")
                                } catch (_: org.json.JSONException) {
                                    Result(false, "模型列表格式无效，需要 data 数组中的 id 字段。")
                                } catch (_: Exception) {
                                    Result(false, "请求失败，请检查网络及接口配置。")
                                }
                            if (active(request))
                                dispatch {
                                    val target =
                                        synchronized(lock) {
                                            if (closed || current !== request || request.cancelled)
                                                null
                                            else {
                                                current = null
                                                request.callback.getAndSet(null)
                                            }
                                        }
                                    target?.invoke(result)
                                }
                        }
                    },
                    Unit,
                )
            current = request
            try {
                worker.execute(request.task)
                true
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                detachLocked()
                false
            }
        }

    private fun active(request: Request): Boolean =
        synchronized(lock) {
            !closed && current === request && !request.cancelled
        }

    fun cancel() = synchronized(lock) { detachLocked() }

    // Called only under lock. No connection I/O, joins, or external callbacks on the caller thread.
    private fun detachLocked() {
        val previous = current ?: return
        current = null
        previous.cancelled = true
        previous.callback.set(null)
        previous.task.cancel(true)
        worker.remove(previous.task)
        previous.connection.getAndSet(null)?.let { connection ->
            disconnects.incrementAndGet()
            cleanup.execute {
                try {
                    connection.disconnect()
                } catch (_: Exception) {} finally {
                    disconnects.decrementAndGet()
                }
            }
        }
    }

    override fun close() =
        synchronized(lock) {
            if (!closed) {
                closed = true
                detachLocked()
                worker.shutdownNow()
                // Already admitted disconnects finish; no Activity or callback is retained.
                cleanup.shutdown()
            }
        }

    private fun perform(request: Request, config: Config, models: Boolean): Result {
        require(
            config.address.length <= 2048 && config.path.length <= 512 && config.key.length <= 4096
        )
        require(config.key.none { it.isISOControl() })
        val base = URL(config.address.trim())
        require(base.protocol in listOf("http", "https") && base.host.isNotBlank())
        require(base.userInfo == null && base.query == null && base.ref == null)
        val path = if (models) "models" else config.path.trim().ifBlank { "/chat/completions" }
        val url = URL(base.toExternalForm().trimEnd('/') + "/" + path.trimStart('/'))
        val connection = open(url)
        request.connection.set(connection)
        try {
            if (!active(request)) throw IOException()
            connection.instanceFollowRedirects =
                false // Never forward a Bearer token to a redirect target.
            connection.useCaches = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.requestMethod = if (models) "GET" else "POST"
            connection.setRequestProperty("Authorization", "Bearer ${config.key.trim()}")
            connection.setRequestProperty("Accept", "application/json")
            if (!models) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(byteArrayOf(123, 125)) }
            }
            if (!active(request)) throw IOException()
            val code = connection.responseCode
            if (!models)
                return Result(
                    code in 200..499,
                    if (code in 200..499) "连接可达（HTTP $code）；不代表鉴权或模型调用成功。"
                    else "连接测试失败（HTTP $code）。",
                )
            if (code !in 200..299) return Result(false, "获取模型失败（HTTP $code）。")
            if (connection.contentLengthLong > MAX_RESPONSE_BYTES) throw ResponseLimit()
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
            val bytes = ByteArrayOutputStream()
            connection.inputStream.use { stream ->
                val buffer = ByteArray(8192)
                while (true) {
                    if (!active(request)) throw IOException()
                    if (System.nanoTime() > deadline) throw SocketTimeoutException()
                    val count = stream.read(buffer)
                    if (count < 0) break
                    if (bytes.size() + count > MAX_RESPONSE_BYTES) throw ResponseLimit()
                    bytes.write(buffer, 0, count)
                }
            }
            val response = bytes.toString("UTF-8")
            // Android's JSON parser has no nesting budget; bound it before recursive parsing.
            var depth = 0
            var quoted = false
            var escaped = false
            for (character in response) {
                if (quoted) {
                    if (escaped) escaped = false
                    else if (character == '\\') escaped = true
                    else if (character == '"') quoted = false
                } else
                    when (character) {
                        '"' -> quoted = true
                        '{',
                        '[' -> {
                            depth++
                            if (depth > 32) throw ResponseLimit()
                        }
                        '}',
                        ']' -> depth--
                    }
            }
            val data =
                JSONObject(response).optJSONArray("data")
                    ?: return Result(false, "模型列表格式无效：缺少 data 数组。")
            if (data.length() > MAX_MODELS) throw ResponseLimit()
            val names = linkedSetOf<String>()
            for (index in 0 until data.length()) {
                val name = (data.optJSONObject(index)?.opt("id") as? String)?.trim().orEmpty()
                if (name.isNotEmpty() && name.length <= 512 && name.none { it.isISOControl() })
                    names.add(name)
            }
            return if (names.isEmpty()) Result(false, "接口未返回可选模型，可手动填写模型名称。")
            else Result(true, "已获取 ${names.size} 个模型，请选择。", names.toList())
        } finally {
            // Cancellation may already have transferred this connection to the cleanup worker.
            if (request.connection.compareAndSet(connection, null)) {
                try {
                    connection.disconnect()
                } catch (_: Exception) {}
            }
        }
    }

    private class ResponseLimit : IOException()

    companion object {
        private const val MAX_RESPONSE_BYTES = 512 * 1024
        private const val MAX_MODELS = 256

        private fun executor(name: String) =
            ThreadPoolExecutor(
                    1,
                    1,
                    10,
                    TimeUnit.SECONDS,
                    ArrayBlockingQueue(1),
                    { task -> Thread(task, name).apply { isDaemon = true } },
                    ThreadPoolExecutor.AbortPolicy(),
                )
                .apply { allowCoreThreadTimeOut(true) }
    }
}
