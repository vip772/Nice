package com.nice.mm.runtime.host.sidepanel

import com.tencent.mm.plugin.messenger.foundation.h2
import com.tencent.mm.storage.l4

private fun verify(value: Boolean, message: String) { check(value) { message } }
private fun row(id: String = "friend", voice: Boolean = false) = mapOf(
    "username" to id, "unReadCount" to "1", "unReadMuteCount" to "2", "atCount" to "1",
    "hbMarkRed" to "1", "attrflag" to "17825796", "msgType" to if (voice) "34" else "1",
    "isSend" to "0", "content" to if (voice) "sender:5:0" else "text")
private fun rejected(owner: PanelServices, action: () -> Unit) {
    val cancels = owner.application.notifications.cancellations
    val notices = android.widget.Toast.shown.size
    verify(runCatching(action).isFailure, "operation must fail")
    verify(owner.application.notifications.cancellations == cancels, "failure cancelled notifications")
    verify(android.widget.Toast.shown.size == notices, "failure reported success")
}

private fun modernChecks() {
    val owner = PanelServices()
    owner.feature.profile = com.nice.mm.core.host.HostProfile.V8080_3220
    val service = h2()
    zp0.j1.current = service
    val native = service.modernMessages
    val message = native.message
    val db = owner.directory.db
    val mark = PanelMarkRead(owner)
    val legacyCalls = gp0.j1.keys.size
    db.conversations += row(voice = true)
    db.voices += mapOf("msgId" to "7", "msgSvrId" to "17", "content" to "sender:5:0")
    for (dirty in listOf(false, true)) {
        for (failure in listOf("none", "return", "throw", "setter")) {
            message.o = dirty
            native.written = null
            native.success = failure != "return"
            native.fail = failure == "throw"
            message.failSetter = failure == "setter"
            db.writes.clear()
            val setters = message.setterCalls
            mark.clear()
            verify(message.setterCalls == setters + 1, "8080 original content setter required once")
            verify(message.field_content == "sender:5:0" && message.o == dirty, "restore content and dirty flag after $failure")
            if (failure == "none") {
                verify(native.written == "sender:5:1" && db.writes.none { it.table == "message" }, "dirty content serialized without fallback")
            } else {
                verify(db.writes.single { it.table == "message" }.args.contentEquals(arrayOf("7", "sender:5:0")), "CAS fallback after $failure")
            }
            verify(android.widget.Toast.shown.last() == "已清空未读", "side shortcut keeps original prompt")
        }
    }
    message.failSetter = false
    val calls = native.writes
    message.field_msgId = 8L
    mark.clear()
    verify(native.writes == calls && message.field_content == "sender:5:0", "mismatched native message untouched")
    verify(zp0.j1.calls > 0 && gp0.j1.keys.size == legacyCalls && service.conversations.calls.isEmpty(), "8080 never invokes old service")
    service.modernConversations.success = false
    rejected(owner) { mark.clear() }
    service.modernConversations.success = true
    db.conversations.clear()
    val cancels = owner.application.notifications.cancellations
    mark.clear()
    verify(android.widget.Toast.shown.last() == "没有未读会话" && owner.application.notifications.cancellations == cancels + 1,
        "empty list preserves side notification and prompt semantics")
    repeat(4096) { db.conversations += row() }
    val before = service.modernConversations.calls.size
    mark.clear()
    verify(service.modernConversations.calls.size == before + 1, "exact capacity accepted, duplicate identities coalesced")
    db.conversations += row()
    rejected(owner) { mark.clear() }
    verify(service.modernConversations.calls.size == before + 1, "over-capacity never applies a prefix")
    db.conversations.clear(); db.conversations += row()
    db.afterRead = Runnable { owner.directory.db = FixtureDb() }
    rejected(owner) { mark.clear() }
    verify(owner.directory.db.writes.isEmpty() && db.opens == db.closes, "changed account rejected before any write, cursors closed")
    println("PASS 8080 exact registered service, dirty setter/serialization and success/failure restoration, CAS, notification semantics, account change, 4096+1")
}

fun main(args: Array<String>) {
    val owner = PanelServices()
    val first = h2()
    gp0.j1.current = first
    owner.directory.db.conversations += row()
    owner.directory.db.conversations += row() // duplicated result must call native once
    val mark = PanelMarkRead(owner)
    mark.clear() // Old production BFS must fail here: registered service is outside x() graph.
    verify(first.conversations.calls == listOf("friend"), "native b0 called once per distinct target")
    verify(gp0.j1.keys == listOf(tn3.c4::class.java), "tn3.c4 registration lookup required")
    verify(gp0.j1.roots == 0, "account field graph must not be scanned")
    verify(owner.application.notifications.cancellations == 1, "success cancels notifications")
    val alert = owner.directory.db.writes.first()
    verify(alert.table == "rconversation" && alert.where == "username=?" && alert.args.contentEquals(arrayOf("friend")), "alert update identity")
    verify(alert.values == mapOf("hbMarkRed" to 0, "attrflag" to 1048580), "preserve other flags while clearing reminder")

    val second = h2()
    gp0.j1.current = second
    mark.clear()
    verify(first.conversations.calls.size == 1 && second.conversations.calls.size == 1, "service receiver not cached")
    val previous = second.conversations
    second.conversations = l4()
    mark.clear()
    verify(previous.calls.size == 1 && second.conversations.calls.size == 1, "storage receiver not cached")
    gp0.j1.current = null
    rejected(owner) { mark.clear() }
    gp0.j1.current = second
    val current = second.conversations
    second.conversations = null
    rejected(owner) { mark.clear() }
    second.conversations = current
    current.success = false
    rejected(owner) { mark.clear() }
    current.success = true
    current.failure = IllegalStateException("native fixture failure")
    rejected(owner) { mark.clear() }
    current.failure = null
    owner.directory.db.failWrites = true
    rejected(owner) { mark.clear() }
    owner.directory.db.failWrites = false

    owner.directory.db.conversations.clear()
    owner.directory.db.conversations += row(voice = true)
    owner.directory.db.voices += mapOf("msgId" to "7", "content" to "sender:5:0")
    mark.clear()
    verify(second.messages.written == "sender:5:1" && second.messages.message.field_content == "sender:5:0", "native voice update and finally restore")
    verify(owner.directory.db.writes.any { it.values["content"] == "sender:5:1" && it.where == "username=? AND content=?" }, "conversation voice CAS")
    second.messages.success = false
    mark.clear()
    verify(owner.directory.db.writes.any { it.table == "message" && it.where == "msgId=? AND content=?" && it.args.contentEquals(arrayOf("7", "sender:5:0")) }, "voice fallback retains CAS")
    verify(PanelMarkRead.playedVoiceContent("sender:5:0:\r\n") == "sender:5:1:\r\n", "voice ending retained")
    verify(PanelMarkRead.playedVoiceContent("sender:5:1") == null, "already-played unchanged")
    verify(owner.directory.db.opens == owner.directory.db.closes, "all cursors closed")
    owner.directory.db.conversations.clear()
    mark.clear()
    verify(android.widget.Toast.shown.last() == "没有未读会话", "empty success")
    owner.active = false
    rejected(owner) { mark.clear() }
    println("PASS actual PanelMarkRead: off-graph registered service, exact key, native once, receiver refresh, missing/failing service no success, alert bits, native/fallback voice CAS, cursors and closed owner")
    modernChecks()

    val gate = PanelServices()
    var calls = 0
    gate.action = { calls++ }
    val ready = java.util.concurrent.CountDownLatch(8)
    val start = java.util.concurrent.CountDownLatch(1)
    val accepted = java.util.concurrent.atomic.AtomicInteger()
    val threads = List(8) { Thread { ready.countDown(); start.await(); if (gate.requestClearUnread()) accepted.incrementAndGet() } }
    threads.forEach { it.start() }
    verify(ready.await(5, java.util.concurrent.TimeUnit.SECONDS), "click threads ready")
    start.countDown()
    threads.forEach { it.join(5000); verify(!it.isAlive, "click thread finished") }
    verify(accepted.get() == 8 && gate.worker.queued.size == 1, "concurrent clicks coalesce to one pending task")
    verify(gate.requestClearUnread() && gate.worker.queued.size == 1, "same generation clicks coalesce")
    gate.worker.drain()
    verify(calls == 1 && gate.requestClearUnread(), "completion opens gate")
    gate.worker.drain()
    gate.worker.reject = true
    verify(!gate.requestClearUnread(), "queue rejection returns false")
    gate.worker.reject = false
    gate.action = { error("fixture operation failed") }
    verify(gate.requestClearUnread(), "failed action admitted")
    gate.worker.drain()
    verify(gate.feature.errors.size == 1 && gate.requestClearUnread(), "failure reported and gate reset")
    gate.worker.drain()
    gate.active = false
    verify(!gate.requestClearUnread(), "closed generation rejects shortcut")
    val other = PanelServices()
    verify(other.requestClearUnread(), "generation gate independent")
    val executorOwner = PanelServices()
    val executor = ExecutorProbe(executorOwner)
    executor.tasks.reject = true
    verify(!executor.tryExecute {} && executorOwner.feature.errors.size == 1, "real executor body reports rejection")
    executor.tasks.reject = false
    var threadOwner: PanelServices? = null
    verify(executor.tryExecute { threadOwner = PanelServices.currentWork.get() }, "executor accepted")
    executor.tasks.queued.removeAt(0)()
    verify(threadOwner === executorOwner && PanelServices.currentWork.get() == null, "worker current owner restored")
    var lateRuns = 0
    verify(executor.tryExecute { lateRuns++ }, "old generation queued")
    executorOwner.active = false
    executor.tasks.queued.removeAt(0)()
    verify(lateRuns == 0 && PanelServices.currentWork.get() == null, "late worker skips inactive owner and cleans thread state")
    verify(!executor.tryExecute {}, "executor rejects inactive generation")
    println("PASS extracted current requestClearUnread/PanelExecutor.tryExecute bodies: coalescing, failure finally reset, queue rejection false, generation isolation and currentWork cleanup")
}
