package com.nice.mm.runtime

import com.nice.mm.core.feature.GroupRealNameTailSettings as T
import com.nice.mm.core.realtail.GroupRealNameTailScheduler
import java.lang.reflect.Method

/** Exact Pat helper and installed before-Hook checks with synthetic host boundaries. */
private class PatProbe(loader: ClassLoader) : AutoCloseable {
    private val type = Class.forName("com.nice.mm.runtime.host.realtail.GroupRealNameTailPat", true, loader)
    private val instance = type.getDeclaredConstructor(ClassLoader::class.java, com.nice.mm.core.host.HostProfile::class.java)
        .also { it.isAccessible = true }.newInstance(loader, RealTailInstallationHarness.PROFILE)
    private val senderMethod = type.getDeclaredMethod("sender", Any::class.java, java.lang.Long.TYPE).also {
        it.isAccessible = true
    }
    private val closeMethod = type.getDeclaredMethod("close").also { it.isAccessible = true }
    private val recentField = type.getDeclaredField("recent").also { it.isAccessible = true }

    fun sender(value: Any?, now: Long): String? = senderMethod.invoke(instance, value, now) as String?
    fun recentSize(): Int = (recentField.get(instance) as Map<*, *>).size
    override fun close() { closeMethod.invoke(instance) }
}

private fun senderOf(instance: Any, value: Any?, now: Long): String? {
    val method = instance.javaClass.getDeclaredMethod("sender", Any::class.java, java.lang.Long.TYPE)
        .also { it.isAccessible = true }
    return method.invoke(instance, value, now) as String?
}

private fun nativePat(
    from: String? = "wxid_fixture_pat_sender",
    patted: String? = "wxid_fixture_pat_target",
    template: String? = "pat-template-fixture",
    created: Long = System.currentTimeMillis(),
    serverId: Long = 1L,
): pc5.cc5 = pc5.cc5().apply {
    d = from
    e = patted
    f = template
    g = created
    i = serverId
}

private fun senderAt(loader: ClassLoader, event: Any?, now: Long): String? {
    val probe = PatProbe(loader)
    return try { probe.sender(event, now) } finally { probe.close() }
}

private fun patHelperContract(loader: ClassLoader) {
    val member = "wxid_fixture_pat_sender"
    val now = 1_700_000_000_000L
    fun timeCase(label: String, created: Long, at: Long, expected: String?) {
        expect(senderAt(loader, nativePat(from = member, created = created), at) == expected, label)
    }

    expect(senderAt(loader, nativePat(from = null), now) == null, "Pat helper rejects null fromUser")
    expect(senderAt(loader, nativePat(from = ""), now) == null, "Pat helper rejects blank fromUser")
    expect(senderAt(loader, nativePat(patted = null), now) == null, "Pat helper rejects null pattedUser")
    expect(senderAt(loader, nativePat(patted = ""), now) == null, "Pat helper rejects blank pattedUser")
    expect(senderAt(loader, nativePat(template = null, created = now), now) == member,
        "Pat template may be null/empty while required identities remain present")
    expect(senderAt(loader, Any(), now) == null, "Pat helper rejects the wrong native class")

    timeCase("zero createTime is admitted", 0L, now, member)
    timeCase("negative createTime follows the no-time path", -1L, now, member)
    timeCase("seconds createTime is converted to milliseconds", now / 1000L, now, member)
    timeCase("millisecond createTime remains milliseconds", now, now, member)
    timeCase("past five-minute edge is inclusive", now - 300_000L, now, member)
    timeCase("future five-minute edge is inclusive", now + 300_000L, now, member)
    timeCase("past timestamp beyond five minutes is rejected", now - 300_001L, now, null)
    timeCase("future timestamp beyond five minutes is rejected", now + 300_001L, now, null)
    timeCase("100,000,000,000 is treated as seconds (inclusive threshold)",
        100_000_000_000L, 100_000_000_000_000L, member)
    timeCase("timestamp just above 100,000,000,000 is treated as milliseconds",
        100_000_000_001L, 100_000_000_001L, member)

    val sliding = PatProbe(loader)
    try {
        val event = nativePat(from = member, created = now, serverId = 601L)
        expect(sliding.sender(event, now - 300_000L) == member,
            "Future-edge event establishes the first duplicate timestamp")
        expect(sliding.sender(event, now - 1L) == null,
            "Same Pat key is suppressed at 299,999 ms and refreshes the duplicate timestamp")
        expect(sliding.sender(event, now + 299_999L) == member,
            "Duplicate is admitted at exactly 300,000 ms from the latest attempt (rolling window)")
    } finally { sliding.close() }

    val exactWindow = PatProbe(loader)
    try {
        val event = nativePat(from = member, created = now, serverId = 602L)
        expect(exactWindow.sender(event, now - 300_000L) == member, "Exact-window fixture first event admitted")
        expect(exactWindow.sender(event, now) == member,
            "Duplicate is admitted when elapsed time is exactly 300,000 ms")
        val changedServerId = nativePat(from = member, created = now, serverId = 603L)
        expect(exactWindow.sender(changedServerId, now) == member,
            "Server ID participates in the duplicate key")
        val changedTemplate = nativePat(from = member, created = now, serverId = 603L, template = "other-template")
        expect(exactWindow.sender(changedTemplate, now) == member,
            "Template participates in the duplicate key")
    } finally { exactWindow.close() }

    val bounded = PatProbe(loader)
    try {
        repeat(140) { index ->
            val event = nativePat(from = "wxid_fixture_pat_$index", created = now, serverId = index.toLong())
            expect(bounded.sender(event, now) != null, "Bounded Pat event $index is admitted")
        }
        expect(bounded.recentSize() <= 128, "Pat duplicate ledger stays within its 128-event bound")
    } finally { bounded.close() }

    val closed = PatProbe(loader)
    val afterClose = nativePat(from = member, created = now, serverId = 604L)
    expect(closed.sender(afterClose, now) == member, "Open Pat helper accepts a valid event")
    closed.close()
    expect(closed.sender(afterClose, now) == null && closed.recentSize() == 0,
        "Closing Pat helper clears duplicate state and rejects later delivery")
}

private fun patEntry(loader: ClassLoader): Method = Class.forName("nv3.r", false, loader).getDeclaredMethod(
    "gj", Class.forName("pc5.cc5", false, loader), String::class.java,
)

private fun patScheduler(owner: Any): GroupRealNameTailScheduler =
    RealTailInstallationHarness.field(owner, owner.javaClass, "scheduler") as GroupRealNameTailScheduler

private fun patServiceInstallAndFilterChecks() = scenario("pat-before-install") { app, h ->
    configured(h, mapOf(T.ENABLED.id() to true, T.MESSAGE_QUERY.id() to true, T.VISIBLE_QUERY.id() to false))

    val entry = patEntry(app.classLoader)
    expect(h.nativeApi.targets().contains(entry), "MESSAGE_QUERY installs the exact nv3.r.gj Pat target")
    expect(h.nativeApi.targets().size == 5, "Pat adds one physical target to the four message-query targets: ${h.nativeApi.targets()}")
    val owner = tailOwner() ?: error("Real tail owner missing after installation")
    val scheduler = patScheduler(owner)
    val receiver = nv3.r()
    val cachedResult = ov3.p().apply { a = "cached template result" }
    val templateCache = mapOf("shared-template" to cachedResult)

    val failureEvent = nativePat(
        from = "wxid_fixture_pat_native_failure", patted = "wxid_fixture_pat_target_a",
        template = "shared-template", serverId = 701L,
    )
    val nativeFailure = IllegalStateException("Pat native-template failure sentinel")
    val failedCall = h.nativeApi.call(entry, receiver, arrayOf(failureEvent, "room@chatroom")) { nativeReceiver, args ->
        expect(nativeReceiver === receiver && args[0] === failureEvent && args[1] == "room@chatroom",
            "Pat failure path preserves native receiver and original arguments")
        expect(scheduler.trackedCount() == 1,
            "Pat event is admitted before proceed even when the native template method fails")
        throw nativeFailure
    }
    var observedFailure: Throwable? = null
    try { failedCall.invoke() } catch (failure: Throwable) { observedFailure = failure }
    expect(observedFailure === nativeFailure && failedCall.nativeFailure === nativeFailure
            && failedCall.nativeCalls == 1,
        "Native Pat failure identity propagates once after before-event delivery")

    val cacheHitEvent = nativePat(
        from = "wxid_fixture_pat_cache_hit", patted = "wxid_fixture_pat_target_b",
        template = "shared-template", serverId = 702L,
    )
    val cacheHit = h.nativeApi.call(entry, receiver, arrayOf(cacheHitEvent, "room@chatroom")) { nativeReceiver, args ->
        expect(nativeReceiver === receiver && args[0] === cacheHitEvent,
            "Cache-hit Pat invocation retains the exact native receiver and Pat object")
        expect(scheduler.trackedCount() == 2,
            "Distinct Pat event is admitted before native template-cache hit returns")
        templateCache[(args[0] as pc5.cc5).f] ?: error("Fixture template cache miss")
    }
    expect(cacheHit.invoke() === cachedResult && cacheHit.nativeResult === cachedResult && cacheHit.nativeCalls == 1,
        "Native template-cache result identity is preserved with one proceed")

    val duplicate = h.nativeApi.call(entry, receiver, arrayOf(cacheHitEvent, "room@chatroom")) { _, _ -> cachedResult }
    expect(duplicate.invoke() === cachedResult && duplicate.nativeCalls == 1
            && scheduler.trackedCount() == 2,
        "Repeated Pat event is deduplicated before native proceed without changing its result")

    val afterValid = scheduler.trackedCount()
    val selfEvent = nativePat(from = NativeData.account, patted = "wxid_fixture_pat_target_self",
        template = "self-template", serverId = 703L)
    val selfCall = h.nativeApi.call(entry, receiver, arrayOf(selfEvent, "room@chatroom")) { _, _ -> cachedResult }
    expect(selfCall.invoke() === cachedResult && selfCall.nativeCalls == 1
            && scheduler.trackedCount() == afterValid,
        "Known self Pat sender is filtered while the native call remains unchanged")

    val nonRoomEvent = nativePat(from = "wxid_fixture_pat_nonroom", patted = "wxid_fixture_pat_target_c",
        template = "nonroom-template", serverId = 704L)
    val nonRoomCall = h.nativeApi.call(entry, receiver, arrayOf(nonRoomEvent, "not-a-room")) { _, _ -> cachedResult }
    expect(nonRoomCall.invoke() === cachedResult && nonRoomCall.nativeCalls == 1
            && scheduler.trackedCount() == afterValid,
        "Non-room Pat is filtered without suppressing its native result")
    val sameEventNowInRoom = h.nativeApi.call(entry, receiver, arrayOf(nonRoomEvent, "room@chatroom")) { _, _ -> cachedResult }
    expect(sameEventNowInRoom.invoke() === cachedResult && sameEventNowInRoom.nativeCalls == 1
            && scheduler.trackedCount() == afterValid,
        "Pat duplicate identity excludes talker, so a same-key replay in a room remains deduplicated")

    disabled(h, T.ENABLED.id())
    assertTailReleased(h)
    expect(h.nativeApi.targets().isEmpty(), "Pat and other real-tail Hooks are removed on close")
    expect(h.errors.isEmpty(), "Pat before/filter scenarios produce no hidden feature errors: ${h.errors}")
}

private fun patDisabledWhenMessageQueryOff() = scenario("pat-query-off") { app, h ->
    configured(h, mapOf(T.ENABLED.id() to true, T.MESSAGE_QUERY.id() to false, T.VISIBLE_QUERY.id() to true))
    val entry = patEntry(app.classLoader)
    expect(!h.nativeApi.targets().contains(entry), "MESSAGE_QUERY=false does not install the Pat target")
    disabled(h, T.ENABLED.id())
    assertTailReleased(h)
}

private fun patStaleHookAfterReopen() = scenario("pat-stale-hook") { app, h ->
    val enabled = mapOf(T.ENABLED.id() to true, T.MESSAGE_QUERY.id() to true, T.VISIBLE_QUERY.id() to false)
    configured(h, enabled)
    val entry = patEntry(app.classLoader)
    val oldHook = h.nativeApi.capture(entry)
    val oldOwner = tailOwner() ?: error("Old real-tail owner missing")
    val oldPat = RealTailInstallationHarness.field(oldOwner, oldOwner.javaClass, "pat")
        ?: error("Old Pat helper missing")
    val event = nativePat(from = "wxid_fixture_pat_stale", patted = "wxid_fixture_pat_stale_target",
        template = "stale-template", serverId = 801L)

    disabled(h, T.ENABLED.id())
    expect(senderOf(oldPat, event, System.currentTimeMillis()) == null,
        "Closed service Pat helper rejects a post-close event")
    expect(h.nativeApi.targets().isEmpty(), "Old generation has unhooked the Pat entry")

    configured(h, enabled)
    val newOwner = tailOwner() ?: error("Replacement real-tail owner missing")
    val newScheduler = patScheduler(newOwner)
    expect(newOwner !== oldOwner && RealTailInstallationHarness.field(newOwner, newOwner.javaClass, "pat") !== oldPat,
        "Reopen creates a new service generation and Pat helper")
    val result = ov3.p().apply { a = "stale callback native result" }
    val stale = h.nativeApi.call(entry, nv3.r(), arrayOf(event, "room@chatroom")) { _, _ -> result }
    expect(stale.invokeCaptured(oldHook) === result && stale.nativeCalls == 1
            && newScheduler.trackedCount() == 0,
        "Captured old before-Hook after close/reopen proceeds once but cannot enter the new generation")
    val current = h.nativeApi.call(entry, nv3.r(), arrayOf(event, "room@chatroom")) { _, _ -> result }
    expect(current.invoke() === result && current.nativeCalls == 1 && newScheduler.trackedCount() == 1,
        "Current generation accepts the same Pat identity after stale callback isolation")

    disabled(h, T.ENABLED.id())
    assertTailReleased(h)
    expect(h.errors.isEmpty(), "Close/reopen Pat callback path has no hidden feature errors: ${h.errors}")
}

internal fun patEventChecks() {
    scenario("pat-helper-contract") { app, _ -> patHelperContract(app.classLoader) }
    patServiceInstallAndFilterChecks()
    patDisabledWhenMessageQueryOff()
    patStaleHookAfterReopen()
    println("PASS Pat event helper and real installer before-Hook checks: bounded timing/dedup, native result/failure, self/room filters, stale-generation isolation; platform/native fixtures only, no ART acceptance")
}
