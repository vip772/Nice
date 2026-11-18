package com.nice.mm.ui

import java.net.HttpURLConnection
import java.net.URL
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

private fun must(value: Boolean, message: String) { if (!value) error(message) }
private fun await(latch: CountDownLatch) = must(latch.await(5, TimeUnit.SECONDS), "timed out")
private class Fake(
    url: URL,
    val code: Int = 200,
    val body: String = "{\"data\":[{\"id\":\"a\"},{\"id\":\"a\"},{\"id\":\"b\"}]}",
    val block: Boolean = false,
    val declaredLength: Long = -1,
) : HttpURLConnection(url) {
    val started = CountDownLatch(1)
    val disconnected = CountDownLatch(1)
    val release = CountDownLatch(1)
    val output = ByteArrayOutputStream()
    val callerIsMain = AtomicBoolean(false)
    var header: String? = null
    override fun connect() { }
    override fun usingProxy() = false
    override fun disconnect() {
        if (Thread.currentThread().name == "main") callerIsMain.set(true)
        disconnected.countDown()
        release.countDown()
    }
    override fun setRequestProperty(key: String, value: String) {
        if (key == "Authorization") header = value
        super.setRequestProperty(key, value)
    }
    override fun getOutputStream() = output
    override fun getResponseCode(): Int {
        started.countDown()
        if (block) {
            while (release.count != 0L) {
                try { release.await(100, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { }
            }
        }
        return code
    }
    override fun getContentLengthLong() = declaredLength
    override fun getInputStream(): InputStream = ByteArrayInputStream(body.toByteArray())
}
private val config = AnalysisApiProbe.Config("http://local.invalid/v1/", "/chat/completions", "test-only")
private fun result(models: Boolean, fake: Fake): AnalysisApiProbe.Result {
    val done = CountDownLatch(1)
    var result: AnalysisApiProbe.Result? = null
    val probe = AnalysisApiProbe({ it() }, { fake })
    try {
        must(if (models) probe.fetchModels(config) { result = it; done.countDown() }
            else probe.testConnection(config) { result = it; done.countDown() }, "admission")
        await(done)
        must(!fake.instanceFollowRedirects, "redirect credential safety")
        await(fake.disconnected)
        return result ?: error("missing result")
    } finally { probe.close() }
}
fun main() {
    val url = URL("http://local.invalid/")
    for (code in listOf(200, 299, 300, 401, 404, 499)) {
        val fake = Fake(url, code)
        must(result(false, fake).success, "test accepts $code")
        must(fake.requestMethod == "POST" && fake.output.toString("UTF-8") == "{}", "POST empty object")
        must(fake.header == "Bearer test-only", "Bearer contract")
    }
    must(!result(false, Fake(url, 500)).success, "500 fails")
    must(result(true, Fake(url)).models == listOf("a", "b"), "deduplicate")
    must(!result(true, Fake(url, 401)).success, "model authentication failure")
    must(!result(true, Fake(url, body = "invalid")).success, "bad JSON")
    must(!result(true, Fake(url, body = "{}")).success, "missing data")
    must(!result(true, Fake(url, body = "{\"data\":[]}")).success, "empty list")
    val tooMany = "{\"data\":[" + (1..257).joinToString(",") { "{\"id\":\"m$it\"}" } + "]}"
    must(!result(true, Fake(url, body = tooMany)).success, "model count limit")
    must(result(true, Fake(url, body = " ".repeat(524289))).message.contains("上限"), "actual response limit")
    must(result(true, Fake(url, declaredLength = 524289)).message.contains("上限"), "declared response limit")
    val clean = "{\"data\":[{\"id\":42},{\"id\":\"\"},{\"id\":\"${"x".repeat(513)}\"},{\"id\":\"ok\"}]}"
    must(result(true, Fake(url, body = clean)).models == listOf("ok"), "reject invalid model ids")
    val urls = LinkedBlockingQueue<String>()
    val delivered = LinkedBlockingQueue<() -> Unit>()
    val callbacks = AtomicInteger()
    val connections = LinkedBlockingQueue<Fake>()
    val probe = AnalysisApiProbe({ delivered.put(it) }, { target ->
        urls.put(target.toExternalForm()); Fake(target).also(connections::put)
    })
    must(probe.fetchModels(config) { callbacks.incrementAndGet() }, "queued delivery")
    val late = delivered.poll(5, TimeUnit.SECONDS) ?: error("no delivery")
    must(urls.take() == "http://local.invalid/v1/models", "model URL ignores completion path")
    probe.cancel()
    late()
    must(callbacks.get() == 0, "cancel suppresses queued callback")
    must(probe.testConnection(config) { callbacks.incrementAndGet() }, "reuse after cancel")
    val closedDelivery = delivered.poll(5, TimeUnit.SECONDS) ?: error("no close delivery")
    probe.close(); probe.close(); closedDelivery()
    must(callbacks.get() == 0, "close suppresses callback")
    must(!probe.testConnection(config) { error("closed") }, "closed rejects")
    val blocked = Fake(url, block = true)
    val blockingProbe = AnalysisApiProbe({ it() }, { blocked })
    must(blockingProbe.fetchModels(config) { error("cancelled callback") }, "start blocking request")
    await(blocked.started)
    blockingProbe.cancel()
    await(blocked.disconnected)
    must(!blocked.callerIsMain.get(), "disconnect must not run on UI caller")
    blockingProbe.close()
    val invalidOpened = AtomicBoolean(false)
    val invalidDone = CountDownLatch(1)
    val invalidProbe = AnalysisApiProbe({ it() }, { invalidOpened.set(true); Fake(it) })
    must(invalidProbe.fetchModels(config.copy(address = "file:///etc/passwd")) { must(!it.success, "invalid URL failure"); invalidDone.countDown() }, "invalid URL admitted for worker validation")
    await(invalidDone)
    must(!invalidOpened.get(), "invalid URL never opened")
    invalidProbe.close()
    val slowCleanupEntered = CountDownLatch(1)
    val releaseCleanup = CountDownLatch(1)
    val stalled = object : HttpURLConnection(url) {
        val started = CountDownLatch(1)
        override fun connect() { }
        override fun usingProxy() = false
        override fun disconnect() {
            slowCleanupEntered.countDown()
            while (releaseCleanup.count != 0L) {
                try { releaseCleanup.await(100, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { }
            }
        }
        override fun getResponseCode(): Int {
            started.countDown()
            while (releaseCleanup.count != 0L) {
                try { releaseCleanup.await(100, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { }
            }
            return 200
        }
        override fun getOutputStream() = ByteArrayOutputStream()
    }
    val opens = AtomicInteger()
    val bounded = AnalysisApiProbe({ it() }, { opens.incrementAndGet(); stalled })
    must(bounded.testConnection(config) { error("cancelled stalled") }, "stalled admitted")
    await(stalled.started)
    bounded.cancel()
    await(slowCleanupEntered)
    repeat(100) { must(!bounded.testConnection(config) { error("cleanup bypass") }, "reject while disconnecting") }
    must(opens.get() == 1, "no new connection during stalled cleanup")
    bounded.close()
    releaseCleanup.countDown()
    repeat(20) {
        val connection = Fake(url, block = true)
        val owner = AnalysisApiProbe({ it() }, { connection })
        must(owner.testConnection(config) { error("stale callback") }, "repeat admission")
        await(connection.started)
        owner.close(); owner.close()
        await(connection.disconnected)
    }
    println("PASS probe: HTTP 200..499, POST/GET URLs, Bearer, models/JSON/bytes limits, queued callback cancellation, worker disconnect, closed rejection and 20 close cycles; fake connections only")
}
