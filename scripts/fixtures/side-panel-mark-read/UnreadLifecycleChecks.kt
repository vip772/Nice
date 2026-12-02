package com.nice.mm.runtime.host.sidepanel

import com.nice.mm.core.lifecycle.SharedTasks
import com.nice.mm.core.lifecycle.TaskOwner
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

private fun verify(v: Boolean, message: String) { check(v) { message } }
private fun await(latch: CountDownLatch) { verify(latch.await(5, TimeUnit.SECONDS), "latch timeout") }
private fun until(test: () -> Boolean) {
    val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (!test()) { verify(System.nanoTime() < end, "task accounting timeout"); java.util.concurrent.locks.LockSupport.parkNanos(100_000) }
}
private fun hold(latch: CountDownLatch) { while (true) { try { latch.await(); return } catch (_: InterruptedException) {} } }
private fun tasks(owner: PanelServices): TaskOwner {
    val f = owner.worker.javaClass.getDeclaredField("tasks"); f.isAccessible = true
    return f.get(owner.worker) as TaskOwner
}
private fun finish(owner: PanelServices) { until { tasks(owner).size() == 0 } }
private fun close(owner: PanelServices) { owner.active = false; owner.worker.close(); finish(owner) }
private fun blockers(owner: PanelServices): CountDownLatch {
    val entered = CountDownLatch(2)
    val release = CountDownLatch(1)
    repeat(2) { owner.worker.execute { entered.countDown(); hold(release) } }
    await(entered)
    return release
}
private fun rejection() {
    val owner = PanelServices()
    val release = blockers(owner)
    try {
        repeat(14) { owner.worker.execute {} }
        verify(tasks(owner).size() == 16, "production owner capacity reached (2 running + 14 queued)")
        verify(!Shortcut.request(owner), "saturated request must return false (old execute silently swallows rejection)")
        verify(owner.feature.errors.any { it is java.util.concurrent.RejectedExecutionException }, "rejection reported")
    } finally { release.countDown() }
    finish(owner)
    val done = CountDownLatch(1)
    owner.action = { done.countDown() }
    verify(Shortcut.request(owner), "retry accepted")
    await(done); finish(owner)
    verify(owner.calls.get() == 1, "rejected shortcut gate reset and retry ran")
    close(owner)
}
private fun cancellation() {
    val old = PanelServices()
    val release = blockers(old)
    verify(Shortcut.request(old), "pending unread accepted")
    verify(tasks(old).size() == 3, "unread queued behind two workers")
    old.active = false
    old.worker.close()
    verify(tasks(old).size() == 2 && !old.worker.cleanupComplete(), "cancelled queued work removed, running work remains charged")
    try { PanelServices(); error("new owner bypassed old running debt") } catch (_: java.util.concurrent.RejectedExecutionException) {}
    release.countDown(); finish(old)
    verify(old.calls.get() == 0 && old.worker.cleanupComplete(), "cancelled unread body never ran")
    val next = PanelServices()
    verify(Shortcut.request(next), "new generation accepted")
    finish(next)
    verify(next.calls.get() == 1, "new generation must not inherit old global clearing flag")
    close(next)
}
private fun failuresAndCycles() {
    repeat(20) { index ->
        val owner = PanelServices()
        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        owner.action = { entered.countDown(); hold(release); error("operation fixture failure") }
        verify(Shortcut.request(owner), "failure task accepted")
        await(entered)
        val accepted = AtomicInteger(); val start = CountDownLatch(1)
        val threads = List(8) { Thread { await(start); if (Shortcut.request(owner)) accepted.incrementAndGet() } }
        threads.forEach { it.start() }; start.countDown()
        threads.forEach { it.join(5000); verify(!it.isAlive, "click thread timeout") }
        verify(accepted.get() == 8 && tasks(owner).size() == 1, "concurrent clicks coalesce")
        release.countDown(); finish(owner)
        verify(owner.feature.errors.size == 1, "operation failure reported once")
        owner.action = { verify(PanelServices.currentWork.get() === owner, "correct worker generation") }
        verify(Shortcut.request(owner), "finally reset failure gate")
        finish(owner)
        verify(owner.calls.get() == 2, "second operation ran in cycle $index")
        close(owner)
        verify(!Shortcut.request(owner), "closed generation rejects request")
    }
}
private fun sharedQueue() {
    SharedTasks(2, 16, 1).use { pool ->
        val errors = java.util.concurrent.CopyOnWriteArrayList<Throwable>()
        val owner = pool.open("queue", 19, errors::add)
        val entered = CountDownLatch(2); val release = CountDownLatch(1)
        repeat(2) { owner.submit { entered.countDown(); hold(release) } }
        await(entered)
        repeat(16) { owner.submit {} }
        verify(pool.queued() == 16 && owner.size() == 18, "real shared queue fully occupied")
        // The larger probe owner separates executor saturation from the production 16-slot owner cap.
        try { owner.submit {}; error("full executor queue admitted extra work") }
        catch (_: java.util.concurrent.RejectedExecutionException) {}
        verify(owner.size() == 18, "executor rejection returned unaccepted task charge")
        release.countDown()
        until { owner.size() == 0 }
        owner.close()
    }
}
fun main(args: Array<String>) {
    when (args.firstOrNull()) {
        "old-rejection" -> rejection()
        "old-cancel" -> cancellation()
        else -> { sharedQueue(); rejection(); cancellation(); failuresAndCycles() }
    }
    println("PASS real SharedTasks/TaskOwner with extracted production PanelExecutor and shortcut gate: saturation rejection/retry, queued cancellation, running debt/new generation, failure finally, eight concurrent clicks and 20 generations")
}
