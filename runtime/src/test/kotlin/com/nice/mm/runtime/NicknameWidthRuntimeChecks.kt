package com.nice.mm.runtime

import android.os.ManualMainQueue
import com.nice.mm.core.feature.GroupNicknameWidthSettings as W
import com.nice.mm.core.lifecycle.DeferredCleanup

/** Real width installer/FeatureContext/RuntimeServices; only Android and native boundaries are doubles. */
private fun widthOwner(): Any? {
    val type = Class.forName("com.nice.mm.runtime.host.nicknamewidth.GroupNicknameWidthRuntime")
    return field(null, type, "activeOwner")
}

private fun widthBind(h: RealTailInstallationHarness, row: Row) {
    val result = Any()
    val call = h.nativeApi.call(binder, com.tencent.mm.ui.chatting.viewitems.b0(),
        arrayOf(row.holder, row.chat, row.message, row.member)) { _, _ ->
        row.view.text = row.nativeText()
        result
    }
    expect(call.invoke() === result && call.nativeCalls == 1, "Width failure never repeats or changes the native binder result")
}

private fun queuedWidthCleanup() = scenario("width-queued-cleanup") { _, h ->
    configured(h, mapOf(W.ENABLED.id() to true))
    val row = Row()
    widthBind(h, row)
    val owner = checkNotNull(widthOwner()) as DeferredCleanup
    h.apply(mapOf(W.ENABLED.id() to false))
    val retired = ManualMainQueue.capture().single()
    expect(!owner.cleanupComplete() && row.view.maxWidth == Int.MAX_VALUE,
        "Worker close retains its main restoration callback")
    owner.close()
    expect(!owner.cleanupComplete() && ManualMainQueue.pendingCount() == 1,
        "A main-thread close retry cannot finish or duplicate already-queued cleanup")
    expect(h.runtimeUsage(W.ID).getValue("cacheBytes") == W.STATE_BYTES,
        "Queued cleanup keeps the entire ledger charged")
    ManualMainQueue.runReady()
    disabled(h, W.ENABLED.id())
    h.assertRuntimeReleased(W.ID)
    expect(owner.cleanupComplete() && row.view.maxWidth == 240, "Main delivery restores the original width")

    configured(h, mapOf(W.ENABLED.id() to true))
    widthBind(h, row)
    retired.run()
    expect(row.view.maxWidth == Int.MAX_VALUE,
        "A replayed retired cleanup callback cannot restore over the current generation")
    disabled(h, W.ENABLED.id())
    h.assertRuntimeReleased(W.ID)
    expect(h.errors.isEmpty(), "Queued cleanup and stale replay report no hidden failure")
}

private fun rejectedWidthCleanup() = scenario("width-rejected-cleanup") { _, h ->
    configured(h, mapOf(W.ENABLED.id() to true))
    val row = Row()
    widthBind(h, row)
    val owner = checkNotNull(widthOwner())
    ManualMainQueue.rejectNextPosts(1)
    h.apply(mapOf(W.ENABLED.id() to false))
    expect(h.registry.states()[W.ID] == "FAILED" && widthOwner() === owner,
        "Rejected main posting retains the actual cleanup owner")
    expect(row.view.maxWidth == Int.MAX_VALUE && ManualMainQueue.pendingCount() == 0,
        "Rejected posting neither changes UI on a worker nor pretends delivery succeeded")
    expect(h.runtimeUsage(W.ID).getValue("cacheBytes") == W.STATE_BYTES
            && h.runtimeUsage(W.ID).getValue("ownedHandles") == 1L,
        "Rejected posting keeps both ledger and owner quota")
    val attempts = h.nativeApi.installAttempts
    h.apply(mapOf(W.ENABLED.id() to true))
    expect(h.nativeApi.installAttempts == attempts && widthOwner() === owner,
        "Reopen waits while the old restoration is queued")
    ManualMainQueue.runReady()
    h.errors.clear()
    configured(h, mapOf(W.ENABLED.id() to true))
    expect(h.registry.states()[W.ID] == "ENABLED" && widthOwner() !== owner && row.view.maxWidth == 240,
        "Successful cleanup retry permits a fresh generation")
    disabled(h, W.ENABLED.id())
    h.assertRuntimeReleased(W.ID)
}

private fun failedWidthWrites() = scenario("width-failed-setters") { _, h ->
    configured(h, mapOf(W.ENABLED.id() to true))
    val row = Row()
    row.view.failWrite = "maxWidth"
    row.view.failAfterWrite = true
    widthBind(h, row)
    expect(row.view.maxWidth == Int.MAX_VALUE && h.errors.isNotEmpty(),
        "Mutation-then-throw leaves the changed width represented in the recovery ledger")
    h.errors.clear()
    disabled(h, W.ENABLED.id())
    h.assertRuntimeReleased(W.ID)
    expect(row.view.maxWidth == 240, "Closing restores a setter that mutated before failing")

    configured(h, mapOf(W.ENABLED.id() to true))
    widthBind(h, row)
    row.view.failAfterWrite = false
    row.view.failWrite = "maxWidth"
    val owner = checkNotNull(widthOwner())
    h.apply(mapOf(W.ENABLED.id() to false))
    ManualMainQueue.runReady()
    expect(!(owner as DeferredCleanup).cleanupComplete() && widthOwner() === owner
            && row.view.maxWidth == Int.MAX_VALUE,
        "A failed restore keeps the original record and owner for a later retry")
    expect(h.runtimeUsage(W.ID).getValue("cacheBytes") == W.STATE_BYTES,
        "Restore failure keeps the deferred cache reservation")
    h.errors.clear()
    disabled(h, W.ENABLED.id())
    h.assertRuntimeReleased(W.ID)
    expect(row.view.maxWidth == 240, "Explicit lifecycle retry restores the previously failed row")
}

private fun bindingFailureLimit() = scenario("width-binding-failure-limit") { _, h ->
    configured(h, mapOf(W.ENABLED.id() to true))
    val before = h.errors.size
    repeat(50) {
        val row = Row()
        row.view.failWrite = "maxWidth"
        widthBind(h, row)
        expect(row.view.maxWidth == 240, "A failed pre-write leaves no width mutation")
    }
    expect(h.registry.states()[W.ID] == "FAILED" && h.nativeApi.targets().isEmpty(),
        "The fiftieth binding failure invalidates and releases this generation")
    h.assertRuntimeReleased(W.ID)
    expect(h.errors.size - before == 11,
        "Source failure reporting retains first five, every tenth, and the final stop report")
    h.errors.clear()
    disabled(h, W.ENABLED.id())
}

private fun widthInstallAndUnhookDebt() = scenario("width-install-unhook-debt") { _, h ->
    h.nativeApi.failInstallTarget = binder
    configured(h, mapOf(W.ENABLED.id() to true))
    expect(h.registry.states()[W.ID] == "FAILED" && h.nativeApi.targets().isEmpty() && widthOwner() == null,
        "Native install failure returns the runtime owner and the partial shared target")
    h.assertRuntimeReleased(W.ID)
    h.nativeApi.clearFailures()
    h.errors.clear()
    configured(h, mapOf(W.ENABLED.id() to true))
    val row = Row()
    widthBind(h, row)
    val retired = h.nativeApi.capture(binder)
    h.nativeApi.failUnhookTarget = binder
    h.apply(mapOf(W.ENABLED.id() to false))
    ManualMainQueue.runReady()
    h.apply(emptyMap<String, Any>())
    expect(h.nativeApi.targets() == setOf(binder)
            && h.runtimeUsage(W.ID).getValue("handles") == 1L
            && h.runtimeUsage("chat_name_sharing").getValue("handles") == 1L,
        "Failed unhook separately retains feature subscription and physical Hook charges")
    expect(row.view.maxWidth == 240 && widthOwner() == null
            && h.runtimeUsage(W.ID).getValue("cacheBytes") == 0L,
        "Successful UI restoration releases only its owner and ledger despite unhook debt")
    val call = h.nativeApi.call(binder, com.tencent.mm.ui.chatting.viewitems.b0(),
        arrayOf(row.holder, row.chat, row.message, row.member)) { _, _ -> null }
    call.invokeCaptured(retired)
    expect(call.nativeCalls == 1 && row.view.maxWidth == 240, "Retired failed-unhook callback cannot reapply width")
    val attempts = h.nativeApi.installAttempts
    configured(h, mapOf(W.ENABLED.id() to true))
    expect(h.nativeApi.installAttempts == attempts, "Retained unhook debt prevents replacement installation")
    h.nativeApi.clearFailures()
    h.errors.clear()
    disabled(h, W.ENABLED.id())
    h.assertRuntimeReleased(W.ID)
    expect(h.nativeApi.targets().isEmpty(), "Unhook retry releases the original native Hook")
}

internal fun nicknameWidthRuntimeChecks() {
    queuedWidthCleanup()
    rejectedWidthCleanup()
    failedWidthWrites()
    bindingFailureLimit()
    widthInstallAndUnhookDebt()
    println("PASS runtime nickname width queued/replayed cleanup, rejection, failed setters, source failure limit and native Hook debt")
}
