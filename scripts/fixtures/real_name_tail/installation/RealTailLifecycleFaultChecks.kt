package com.nice.mm.runtime

import android.app.Application
import android.os.ManualMainQueue
import android.util.AtomicFile
import com.nice.mm.core.feature.FeatureDefinitions
import com.nice.mm.core.feature.GroupRealNameTailSettings as T
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.realtail.GroupRealNameTailStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Genuine installer failures; only Android delivery, native Hook/queue and storage boundaries fail. */
private var faultAssertions = 0
private fun verifyFault(value: Boolean, message: String) {
    faultAssertions++
    check(value) { message }
}
private val tailBytes get() = FeatureDefinitions.all().first { it.id() == T.ID }.budget().cacheBytes()
private fun service() = checkNotNull(tailOwner()) { "Missing installed tail owner" }
private fun serviceField(owner: Any, name: String) = field(owner, owner.javaClass, name)
private fun store(owner: Any) = serviceField(owner, "store") as GroupRealNameTailStore
private fun cacheUsage(h: RealTailInstallationHarness) = h.runtimeUsage(T.ID).getValue("cacheBytes")
private fun reported(h: RealTailInstallationHarness, message: String) =
    h.errors.any { failure -> generateSequence(failure) { it.cause }.any { it.message == message } }
private fun enableFaultTail(h: RealTailInstallationHarness) {
    repeat(5) {
        configured(h, mapOf(T.ENABLED.id() to true))
        if (h.registry.states()[T.ID] == "ENABLED") return
    }
    error("Tail failed to recover: ${h.registry.states()}, ${h.errors}")
}
private fun deliverFaultResponse(h: RealTailInstallationHarness, scene: com.tencent.mm.plugin.remittance.model.i,
                                 masked: String, captured: io.github.libxposed.api.XposedInterface.Hooker? = null) {
    scene.r.f = masked
    val result = Any()
    val call = h.nativeApi.call(before, scene, arrayOf(0, 0, 0, "", null, byteArrayOf())) { _, _ -> result }
    val actual = if (captured == null) call.invoke() else call.invokeCaptured(captured)
    verifyFault(actual === result && call.nativeCalls == 1, "Failed/late response still invokes native exactly once")
}
private fun beginFaultQuery(h: RealTailInstallationHarness, member: String, blankName: Boolean = false): Pair<Row, com.tencent.mm.plugin.remittance.model.i> {
    val previous = com.tencent.mm.modelbase.r1.sent.size
    val row = Row(member)
    if (blankName) {
        val call = h.nativeApi.call(binder, com.tencent.mm.ui.chatting.viewitems.b0(),
            arrayOf(row.holder, row.chat, row.message, row.member)) { _, _ ->
            row.view.text = ""; row.view.visibility = android.view.View.VISIBLE; null
        }
        call.invoke()
        verifyFault(call.nativeCalls == 1, "Native row with a missing nickname executes once")
        settle(h)
    } else bind(h, row)
    return row to nextScene(h, previous)
}

private fun queryCancellationDebt() = scenario("fault-cancel") { _, h ->
    enableFaultTail(h)
    val owner = service()
    val (_, scene) = beginFaultQuery(h, "wxid_fault_cancel")
    com.tencent.mm.modelbase.r1.failCancel = true
    try {
        h.apply(mapOf(T.ENABLED.id() to false)); settle(h)
        verifyFault(h.registry.states()[T.ID] == "FAILED", "Failed native cancel keeps feature in failed cleanup")
        verifyFault(tailOwner() === owner && !(owner as DeferredCleanup).cleanupComplete(), "Pending request keeps actual service owned")
        verifyFault(cacheUsage(h) == tailBytes, "Failed cancel retains complete tail ledger")
        verifyFault(!com.tencent.mm.modelbase.r1.cancelled.contains(scene), "Failed cancellation is not reported as native completion")
        verifyFault(reported(h, "fixture query cancel"), "Failed native cancellation remains observable after invalidation")
        val attempts = h.nativeApi.installAttempts
        configured(h, mapOf(T.ENABLED.id() to true))
        verifyFault(h.nativeApi.installAttempts == attempts && tailOwner() === owner, "Reopen cannot overlap retained cancellation debt")
    } finally { com.tencent.mm.modelbase.r1.failCancel = false }
    disabled(h, T.ENABLED.id())
    assertTailReleased(h)
    verifyFault(com.tencent.mm.modelbase.r1.cancelled.contains(scene), "Explicit lifecycle retry cancels the original scene")
    enableFaultTail(h)
    verifyFault(service() !== owner, "New generation starts only after native cancel succeeds")
    disabled(h, T.ENABLED.id()); assertTailReleased(h)
}

private fun unhookDebt() = scenario("fault-unhook") { _, h ->
    enableFaultTail(h)
    val row = Row("wxid_fault_unhook")
    populate(h, row)
    val captured = h.nativeApi.capture(binder)
    h.nativeApi.failUnhookTarget = binder
    try {
        h.apply(mapOf(T.ENABLED.id() to false)); settle(h)
        verifyFault(h.registry.states()[T.ID] == "FAILED", "Native unhook failure retains failed cleanup")
        verifyFault(h.nativeApi.targets() == setOf(binder), "Only failed physical Hook remains")
        verifyFault(h.runtimeUsage(T.ID).getValue("handles") > 0, "Failed feature subscription stays charged")
        verifyFault(h.runtimeUsage("chat_name_sharing").getValue("handles") == 1L, "Failed physical adapter remains separately charged")
        verifyFault(spans(row, "RealNameTailSpan").isEmpty(), "Independent UI cleanup still restores row despite unhook failure")
        val nativeText = row.nativeText()
        val call = h.nativeApi.call(binder, com.tencent.mm.ui.chatting.viewitems.b0(),
            arrayOf(row.holder, row.chat, row.message, row.member)) { _, _ -> row.view.text = nativeText; null }
        call.invokeCaptured(captured)
        verifyFault(call.nativeCalls == 1 && row.view.text === nativeText, "Failed retired Hook cannot reapply decoration")
        val attempts = h.nativeApi.installAttempts
        configured(h, mapOf(T.ENABLED.id() to true))
        verifyFault(h.nativeApi.installAttempts == attempts, "Retained unhook debt blocks overlapping installation")
    } finally { h.nativeApi.clearFailures() }
    disabled(h, T.ENABLED.id()); assertTailReleased(h)
    verifyFault(h.nativeApi.targets().isEmpty() && h.runtimeUsage("chat_name_sharing").values.all { it == 0L }, "Unhook retry releases physical and feature ledgers")
    enableFaultTail(h); disabled(h, T.ENABLED.id()); assertTailReleased(h)
}

private fun restorationAndPersistenceDebt() = scenario("fault-restoration") { _, h ->
    enableFaultTail(h)
    val row = Row("wxid_fault_restore")
    populate(h, row)
    val owner = service()
    AtomicFile.failWrite = true
    try {
        // close() runs on the explicit worker boundary: both main cleanup enqueue attempts fail.
        ManualMainQueue.rejectNextPosts(2)
        h.apply(mapOf(T.ENABLED.id() to false)); settle(h)
        verifyFault(tailOwner() === owner && cacheUsage(h) == tailBytes, "Rejected cleanup delivery and failed save retain owner/ledger")
        verifyFault(spans(row, "RealNameTailSpan").isNotEmpty(), "Rejected main enqueue cannot claim the decorated row was restored")
        verifyFault(serviceField(owner, "uiClean") == false && serviceField(owner, "finalSaved") == false, "Undelivered restoration and failed persistence stay incomplete")
        verifyFault(reported(h, "Real-name UI cleanup unavailable"), "Rejected cleanup delivery remains observable after invalidation")
        verifyFault(reported(h, "fixture persistence write"), "Failed final persistence remains observable after invalidation")
        row.view.failWrite = "text"
        h.apply(emptyMap<String, Any>()); settle(h)
        verifyFault(tailOwner() === owner && serviceField(owner, "uiClean") == false, "Actual TextView restoration failure retains row cleanup debt")
        verifyFault(!(owner as DeferredCleanup).cleanupComplete() && cacheUsage(h) == tailBytes, "Restoration/save failure cannot release the cache wrapper")
        verifyFault(reported(h, "text"), "Actual row restoration failure remains observable after invalidation")
    } finally { AtomicFile.failWrite = false; row.view.failWrite = null }
    disabled(h, T.ENABLED.id()); assertTailReleased(h)
    verifyFault(spans(row, "RealNameTailSpan").isEmpty() && row.view.text.toString() == "Native nickname", "Successful retry restores actual native row")
    val file = java.io.File(System.getProperty("nice.realtail.files"), "files/Nice_real_name_tail.bin")
    verifyFault(file.isFile && file.length() > 0, "Successful final persistence produces a bounded account snapshot")
}

private fun runningWorkerDebt() = scenario("fault-running-worker") { _, h ->
    enableFaultTail(h)
    val owner = service()
    val (row, scene) = beginFaultQuery(h, "wxid_fault_worker", blankName = true)
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    NativeData.readEntered = entered; NativeData.readRelease = release
    try {
        deliverFaultResponse(h, scene, "*工")
        ManualMainQueue.runReady()
        verifyFault(entered.await(2, TimeUnit.SECONDS), "Real contact worker entered native database boundary")
        verifyFault(tailTasks() == 1, "Running database read owns the serial worker slot")
        h.apply(mapOf(T.ENABLED.id() to false)); ManualMainQueue.runReady()
        verifyFault(tailTasks() == 1 && tailOwner() === owner && cacheUsage(h) == tailBytes, "Invalidation does not release a running worker or its ledger")
        verifyFault(!(owner as DeferredCleanup).cleanupComplete(), "Worker actual exit is required for cleanup completion")
        val attempts = h.nativeApi.installAttempts
        h.apply(mapOf(T.ENABLED.id() to true)); ManualMainQueue.runReady()
        verifyFault(h.nativeApi.installAttempts == attempts && tailOwner() === owner, "Reopen waits for the blocked old worker")
    } finally {
        release.countDown(); NativeData.readEntered = null; NativeData.readRelease = null
    }
    settle(h)
    enableFaultTail(h)
    verifyFault(service() !== owner, "Replacement generation follows actual worker exit")
    verifyFault(spans(row, "RealNameTailSpan").isEmpty(), "Retired database result cannot mutate a restored old row")
    disabled(h, T.ENABLED.id()); assertTailReleased(h)
}

private fun identityReplacement(databaseOnly: Boolean) = scenario(if (databaseOnly) "fault-db" else "fault-account") { app, h ->
    enableFaultTail(h)
    val oldOwner = service()
    val member = if (databaseOnly) "wxid_fault_db" else "wxid_fault_account"
    val (row, scene) = beginFaultQuery(h, member)
    val retiredHook = h.nativeApi.capture(before)
    if (databaseOnly) gp0.j1.storage = gp0.j1.Storage() else NativeData.account = "wxid_fixture_replacement"
    app.callbacks.toList().forEach { it.onActivityResumed(row.activity) }
    settle(h)
    verifyFault(h.recoveryRequests.get() > 0 && h.registry.states()[T.ID] == "FAILED", "Identity replacement invalidates old real session and requests managed reinstall")
    verifyFault(store(oldOwner).cachedTail(member).isEmpty(), "Unanswered old request has no cached success")
    deliverFaultResponse(h, scene, "*旧", retiredHook)
    verifyFault(store(oldOwner).cachedTail(member).isEmpty(), "Retired response cannot populate invalidated store")
    enableFaultTail(h)
    val newOwner = service()
    verifyFault(newOwner !== oldOwner && store(newOwner).cachedTail(member).isEmpty(), "Reinstalled service cannot inherit a stale pending result")
    val (_, currentScene) = beginFaultQuery(h, member)
    deliverFaultResponse(h, scene, "*迟", retiredHook)
    verifyFault(store(newOwner).cachedTail(member).isEmpty(), "Old physical callback cannot complete new generation request")
    deliverFaultResponse(h, currentScene, "*新"); settle(h)
    verifyFault(store(newOwner).cachedTail(member) == "*新", "Replacement account/database accepts only its current scene")
    disabled(h, T.ENABLED.id()); assertTailReleased(h)
}

private fun installerCapacityRefusal() = scenario("fault-capacity") { app, h ->
    val budget = RealTailInstallationHarness.budget(h.services, RuntimeServices::class.java, "cacheBytes")
    val occupied = budget.reserve(T.ID, tailBytes)
    try {
        h.apply(mapOf(T.ENABLED.id() to true)); settle(h)
        verifyFault(h.registry.states()[T.ID] == "FAILED", "Actual installer rejects a full feature cache partition")
        verifyFault(cacheUsage(h) == tailBytes, "Rejected service never acquires or releases the preexisting reservation")
        verifyFault(h.nativeApi.targets().isEmpty() && app.callbacks.isEmpty(), "Capacity refusal leaves no physical Hook or lifecycle subscription")
        disabled(h, T.ENABLED.id())
        verifyFault(tailOwner() == null && tailTasks() == 0, "Rejected partial service releases owned lane on lifecycle retry")
        verifyFault(h.runtimeUsage(T.ID).filterKeys { it != "cacheBytes" }.values.all { it == 0L }, "Capacity refusal returns all accepted non-cache resources")
    } finally { occupied.close() }
    h.assertRuntimeReleased(T.ID)
    enableFaultTail(h)
    verifyFault(cacheUsage(h) == tailBytes, "Unchanged declared capacity accepts a normal generation after reservation release")
    disabled(h, T.ENABLED.id()); assertTailReleased(h)
}

internal fun lifecycleFaultChecks(selected: Set<String> = emptySet()) {
    val scenarios = linkedMapOf<String, () -> Unit>(
        "cancel" to ::queryCancellationDebt,
        "unhook" to ::unhookDebt,
        "restoration" to ::restorationAndPersistenceDebt,
        "worker" to ::runningWorkerDebt,
        "account" to { identityReplacement(databaseOnly = false) },
        "database" to { identityReplacement(databaseOnly = true) },
        "capacity" to ::installerCapacityRefusal,
    )
    require(selected.all { it in scenarios }) { "Unknown fault scenario: $selected" }
    for ((name, action) in scenarios) if (selected.isEmpty() || name in selected) {
        action()
        println("PASS actual tail lifecycle fault scenario: $name")
    }
    println("PASS actual tail service fault paths: $faultAssertions assertions; scenarios=${if (selected.isEmpty()) scenarios.keys else selected}; platform/native boundaries, no ART/device acceptance")
}
fun main(args: Array<String>) { lifecycleFaultChecks(args.toSet()) }
