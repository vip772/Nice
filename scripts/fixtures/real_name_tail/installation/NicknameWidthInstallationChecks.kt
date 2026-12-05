package com.nice.mm.runtime

import com.nice.mm.core.feature.GroupNicknameWidthSettings as W

private fun invokeNativeBind(h: RealTailInstallationHarness, row: Row) {
    val call = h.nativeApi.call(
        binder,
        com.tencent.mm.ui.chatting.viewitems.b0(),
        arrayOf(row.holder, row.chat, row.message, row.member),
    ) { _, _ ->
        row.view.text = row.nativeText()
        null
    }
    call.invoke()
}

internal fun nicknameWidthLifecycle() {
    scenario("nickname-width-lifecycle") { _, h ->
        val row = Row()
        configured(h, mapOf(W.ENABLED.id() to true))
        expect(h.registry.states()[W.ID] == "ENABLED", "The actual RuntimeFeatures installer enables nickname width: ${h.errors}")
        expect(h.nativeApi.targets() == setOf(binder), "Nickname width adds only the exact binder physical Hook")
        expect(h.sharedSubscriptions("chatNameBindings")[binder] == listOf(W.ID), "Nickname width owns its binder subscription")

        val nativeFailure = IllegalStateException("nickname width native binder sentinel")
        val failed = h.nativeApi.call(
            binder,
            com.tencent.mm.ui.chatting.viewitems.b0(),
            arrayOf(row.holder, row.chat, row.message, row.member),
        ) { _, _ -> throw nativeFailure }
        var observed: Throwable? = null
        try { failed.invoke() } catch (failure: Throwable) { observed = failure }
        expect(observed === nativeFailure && failed.nativeCalls == 1 && row.view.maxWidth == 240,
            "Native binder failure propagates once without changing width")

        bind(h, row)
        expect(row.view.maxWidth == Int.MAX_VALUE && row.view.text.toString() == "Native nickname"
                && row.view.maxLines == 1 && row.view.ellipsize == android.text.TextUtils.TruncateAt.END,
            "Group bind changes only maxWidth and retains native text/ellipsis/line count")
        row.chat.room = "wxid_fixture_private"
        bind(h, row)
        expect(row.view.maxWidth == 240, "Recycled private-chat row restores its original width")
        row.chat.room = "alternate@im.chatroom"
        bind(h, row)
        expect(row.view.maxWidth == Int.MAX_VALUE, "The verified alternate group suffix is admitted")

        disabled(h, W.ENABLED.id())
        h.assertRuntimeReleased(W.ID)
        expect(row.view.maxWidth == 240 && h.nativeApi.targets().isEmpty(),
            "Disable restores the current view and releases the shared Hook")
        expect(h.errors.isEmpty(), "No hidden nickname width installation/cleanup errors: ${h.errors}")
    }

    scenario("nickname-width-capacity") { _, h ->
        configured(h, mapOf(W.ENABLED.id() to true))
        val rows = (0..512).map { Row("width_member_$it") }
        rows.forEach { invokeNativeBind(h, it) }
        expect(rows.take(512).all { it.view.maxWidth == Int.MAX_VALUE },
            "All 512 admitted weak view records apply the source width change")
        expect(rows[512].view.maxWidth == 240,
            "The 513th record is refused without leaving an unowned width mutation")
        expect(h.runtimeUsage(W.ID).getValue("cacheBytes") == W.STATE_BYTES,
            "The fixed ledger reservation remains charged while active")
        expect(h.errors.isNotEmpty(), "Capacity refusal is reported")
        h.errors.clear()

        disabled(h, W.ENABLED.id())
        h.assertRuntimeReleased(W.ID)
        expect(rows.all { it.view.maxWidth == 240 }, "Close restores every admitted view and leaves the refused view untouched")
        expect(h.nativeApi.targets().isEmpty() && h.errors.isEmpty(), "Capacity scenario releases Hook and budget cleanly")
    }
    println("PASS actual nickname width installer, shared binder, host failure, private-row reuse, suffix matching, capacity and restore")
}
