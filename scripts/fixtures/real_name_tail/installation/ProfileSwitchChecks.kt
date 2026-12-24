package com.nice.mm.runtime

import com.nice.mm.core.feature.GroupRealNameTailSettings as T
import com.nice.mm.core.host.DexLocator
import com.nice.mm.core.host.HostBuildInfo
import com.nice.mm.core.host.HostIdentity
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment

/** Only synthetic member IDs. The contact service fixture records an in-memory handoff. */
internal fun profileSwitchChecks() = scenario("contact-switches") { app, h ->
    val profile = RealTailInstallationHarness.PROFILE
    val sent = com.tencent.mm.modelbase.r1.sent
    val calls = b41.n7.calls
    calls.clear()
    h.registerCapability(HostDomains.DEX) {
        val source = HostIdentity.Source("synthetic-tail", 1, 1)
        val build = HostBuildInfo("com.tencent.mm", profile.versionCode(),
            if (profile == com.nice.mm.core.host.HostProfile.V8080_3220) "8.0.80" else "8.0.78", 1,
            listOf(HostBuildInfo.SourceInventory(source, emptyList(), 0)), true)
        val identity = HostIdentity(build, "com.tencent.mm", app.classLoader,
            listOf(HostIdentity.LoaderSource(app.classLoader, Any(), source)), profile)
        DexLocator(identity, { error("Synthetic contact service must match the reviewed signature") },
            HostEnvironment::requireWorker, 1)
    }
    configured(h, mapOf(T.ENABLED.id() to true, T.MESSAGE_QUERY.id() to false, T.VISIBLE_QUERY.id() to false))
    expect(h.nativeApi.targets() == setOf(binder, refresh), "Display-only tail installs no query or message target")
    val row = Row("wxid_fixture_local")
    bind(h, row)
    expect(sent.isEmpty() && calls.isEmpty() && h.runtimeUsage(T.ID)["capabilityLeases"] == 1L,
        "Both automatic query switches off leave only directory ownership")
    disabled(h, T.ENABLED.id())
    assertTailReleased(h)
    configured(h, mapOf(T.ENABLED.id() to true, T.VISIBLE_QUERY.id() to true, T.SHOW_REGION.id() to true))
    expect(h.nativeApi.targets() == setOf(binder, refresh, before) && h.runtimeUsage(T.ID)["capabilityLeases"] == 2L,
        "Region owns its DEX lease, with message and Pat disabled ${h.errors}")
    populate(h, row)
    expect(calls == listOf(row.member), "Missing optional region uses its existing synthetic service once")
    repeat(3) { bind(h, row) }
    expect(calls.size == 1 && sent.size == 1, "Rebinding preserves the existing contact cooldown and cached tail")
    disabled(h, T.ENABLED.id())
    assertTailReleased(h)
    configured(h, mapOf(T.ENABLED.id() to true, T.VISIBLE_QUERY.id() to false, T.SHOW_REGION.id() to false))
    bind(h, row)
    expect(row.view.text.contains("三") && calls.size == 1 && sent.size == 1,
        "Restored local display keeps both query switches off without another service handoff")
    disabled(h, T.ENABLED.id())
    assertTailReleased(h)
    expect(h.errors.isEmpty(), "Contact switch lifecycle errors ${h.errors}")
    println("PASS display-only switches, local cache, synthetic service typing, cooldown and lease release")
}
