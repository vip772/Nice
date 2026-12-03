package com.nice.mm.runtime.host.grouprename

import android.os.Handler
import com.nice.mm.core.RenameHarness
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicInteger

private fun await(latch: CountDownLatch) = check(latch.await(5, TimeUnit.SECONDS))
private fun complete(lane: GroupRenameResources) {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (!lane.complete()) {
        check(System.nanoTime() < deadline) { "lane did not release after actual exit" }
        Thread.yield()
    }
}
private fun refused(action: () -> Unit) {
    try { action() } catch (_: RejectedExecutionException) { return }
    error("capacity unexpectedly accepted")
}
private fun queuedAndRunning() {
    RenameHarness().use { host ->
        val lane = GroupRenameResources(host.context)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val ran = AtomicInteger()
        check(lane.execute { entered.countDown(); await(release); ran.incrementAndGet() })
        await(entered)
        repeat(256) { check(lane.execute(1) { error("closed queued work ran") }) }
        var captured = false
        refused { lane.capture(1) { captured = true; {} } }
        check(!captured)
        lane.close()
        check(!lane.complete())
        refused { GroupRenameResources(host.context) }
        release.countDown()
        complete(lane)
        check(ran.get() == 1 && host.errors.isEmpty())
    }
    println("PASS real lane 256 queue bound, pre-capture refusal, running close and blocked cross-generation reopen")
}
private fun bytesAndCapture() {
    RenameHarness().use { host ->
        val lane = GroupRenameResources(host.context)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val producer = Thread {
            check(!lane.capture(4L * 1024 * 1024) {
                entered.countDown(); await(release); { error("closed capture applied") }
            })
        }
        producer.start(); await(entered)
        refused { lane.execute(1) {} }
        lane.close(); check(!lane.complete())
        refused { GroupRenameResources(host.context) }
        release.countDown(); producer.join(5000)
        check(!producer.isAlive)
        complete(lane)
    }
    RenameHarness().use { host ->
        val lane = GroupRenameResources(host.context)
        try { lane.capture(4L * 1024 * 1024) { error("fixture capture") }; error("capture exception lost") }
        catch (expected: IllegalStateException) { check(expected.message == "fixture capture") }
        val done = CountDownLatch(1)
        check(lane.execute(4L * 1024 * 1024) { done.countDown() }); await(done)
        lane.close(); complete(lane)
    }
    println("PASS real lane exact 4MiB bound, active synchronous capture, capture rollback and close accounting")
}
private fun timersAndReopen() {
    repeat(20) {
        RenameHarness().use { host ->
            val lane = GroupRenameResources(host.context)
            repeat(256) { check(lane.delay(600000, 1) { error("closed timer applied") }) }
            refused { lane.delay(0, 1) {} }
            lane.close(); complete(lane); Handler.fire()
            check(Handler.size() == 0)
        }
    }
    RenameHarness().use { host ->
        val lane = GroupRenameResources(host.context)
        Handler.accept = false
        check(!lane.delay(1, 4L * 1024 * 1024) {})
        Handler.accept = true
        val done = CountDownLatch(1)
        check(lane.delay(0, 4L * 1024 * 1024) { done.countDown() })
        refused { lane.delay(0, 1) {} }
        Handler.fire(); await(done)
        lane.close(); complete(lane)
        check(host.errors.size == 1)
    }
    RenameHarness().use { host ->
        val lane = GroupRenameResources(host.context)
        val done = CountDownLatch(1)
        check(lane.execute { error("fixture business") })
        check(lane.execute { done.countDown() }); await(done)
        check(host.errors.single().message == "fixture business")
        host.close()
        check(!lane.execute { error("invalidated body ran") })
        lane.close(); complete(lane)
    }
    println("PASS real timers count/byte bounds, platform refusal rollback, 20 reopen rounds, error isolation and invalidation")
}
private fun textSemantics() {
    val names = GroupRenameText.variables.withIndex().associate { it.value to "value${it.index}" }
    check(GroupRenameText.apply(GroupRenameText.variables.joinToString("|"), names) == (0..9).joinToString("|") { "value$it" })
    check(GroupRenameText.escape("<&>" + 34.toChar() + 39.toChar()) == "&lt;&amp;&gt;" + "&" + "quot;" + "&" + "apos;")
    val notice = GroupRenameText.notice("%userName% %userWxid%", mapOf("%userName%" to "<&", "%userWxid%" to "wxid"), "#576B95", "room@chatroom")
    check(notice.startsWith("&lt;&amp; <_wc_custom_link_") && notice.endsWith(">wxid</_wc_custom_link_>"))
    repeat(50) { check(GroupRenameText.choose("  first || || second ") in setOf("first", "second")) }
    check(GroupRenameText.choose(" || ").isEmpty())
    val at = requireNotNull(GroupRenameText.parseAt("[AtWx=a] [AtWx=a] [AtWx=notify@all]") { if (it == "notify@all") "所有人" else "A" })
    check(at.members == listOf("a", "notify@all") && at.content.contains("@所有人") && !at.content.contains("AtWx"))
    check(GroupRenameText.parseAt("ordinary text") { it } == null)
    for (action in listOf<() -> Unit>(
        { GroupRenameText.apply("%userName%".repeat(1000), mapOf("%userName%" to "x".repeat(4096))) },
        { GroupRenameText.notice("%userName%".repeat(1000), mapOf("%userName%" to "<".repeat(4096)), "#576B95", "r@chatroom") },
        { GroupRenameText.parseAt("[AtWx=a]".repeat(1000)) { "x".repeat(4096) } },
    )) {
        try { action(); error("expanded capacity accepted") } catch (_: IllegalArgumentException) { }
    }
    println("PASS production ten variables, random alternatives, XML escaping, source AtWx conversion and unique member metadata")
}
private fun directoryBoundaries() {
    val host = com.nice.mm.runtime.host.HostDirectory()
    val primary = Any(); val overlay = Any()
    host.wrapper.b.a = primary; host.wrapper.b.b = overlay
    val rooms = GroupRenameDirectory(host)
    check(rooms.ownsWrite(primary) && rooms.ownsWrite(overlay) && !rooms.ownsWrite(Any()))
    check(rooms.sameAccount())
    val data = byteArrayOf(10, 6, 10, 1, 97, 18, 1, 65)
    host.wrapper.columns = arrayOf("a", "", data.clone())
    val values = android.content.ContentValues()
    values.put("memberlist", "a"); values.put("roomdata", data)
    val captured = GroupRenameDirectory.capture("r@chatroom", values)
    data[7] = 66
    check(rooms.snapshot("r@chatroom", captured)?.names()?.get("a") == "A")
    values.put("roomdata", "hex->0a060a0161120143")
    val rawHex = GroupRenameDirectory.capture("r@chatroom", values)
    check(rawHex.data is String && GroupRenameDirectory.captureWeight("r@chatroom", values) > 512)
    check(rooms.snapshot("r@chatroom", rawHex)?.names()?.get("a") == "C")
    check(host.wrapper.queries == host.wrapper.closes && host.wrapper.closes == 2)
    values.put("roomdata", ByteArray(262145))
    try { GroupRenameDirectory.captureWeight("r@chatroom", values); error("oversize native value accepted") }
    catch (_: IllegalArgumentException) { }
    host.currentAccount = "account-2"
    check(!rooms.sameAccount())
    try { rooms.snapshot("r@chatroom"); error("replaced account queried") }
    catch (_: IllegalStateException) { }
    check(host.wrapper.queries == 2)
    host.currentAccount = "account-1"; host.wrapper.b.b = Any()
    check(!rooms.sameAccount())
    host.wrapper.b.a = null
    val fallback = GroupRenameDirectory(host)
    check(fallback.ownsWrite(host.wrapper.b.b) && fallback.sameAccount())
    println("PASS production directory primary/overlay/fallback identities, account replacement, copied blobs, deferred hex and bounded capture")
}
private fun bootstrapOrdering() {
    RenameHarness().use { host ->
        val lane = GroupRenameResources(host.context, initiallyPaused = true)
        val order = java.util.concurrent.CopyOnWriteArrayList<Int>()
        val done = CountDownLatch(1)
        lane.execute { order.add(1) }; lane.execute { order.add(2); done.countDown() }
        check(order.isEmpty())
        lane.start(); await(done)
        check(order.toList() == listOf(1, 2))
        lane.close(); complete(lane)
    }
    println("PASS production paused bootstrap preserves preload-before-event order without baseline/hook gap")
}
fun main() {
    bootstrapOrdering()
    directoryBoundaries()
    queuedAndRunning()
    bytesAndCapture()
    timersAndReopen()
    textSemantics()
    installationChecks()
}
