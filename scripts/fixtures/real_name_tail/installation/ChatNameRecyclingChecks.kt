package com.nice.mm.runtime

import android.view.View
import com.nice.mm.core.feature.GroupNicknameWidthSettings as W
import com.nice.mm.core.feature.GroupRealNameTailSettings as T
import com.nice.mm.core.feature.MemberTitleSettings as M
import com.nice.mm.core.realtail.GroupRealNameTailStore

/** Exercise the real binder chain with one native holder repeatedly reassigned to different members. */
internal fun chatNameRecyclingChecks() {
    for (tailFirst in listOf(false, true)) scenario("nickname-row-reuse-$tailFirst") { _, h ->
        configured(h, mapOf(M.SHOW_MEMBER.id() to true, W.ENABLED.id() to tailFirst))
        val order = if (tailFirst) listOf(T.ENABLED, M.ENABLED) else listOf(M.ENABLED, T.ENABLED)
        order.forEach { configured(h, mapOf(it.id() to true)) }
        val row = Row("wxid_fixture_recycle_first")
        val other = "wxid_fixture_recycle_second"
        val owner = checkNotNull(tailOwner())
        val store = field(owner, owner.javaClass, "store") as GroupRealNameTailStore
        check(store.saveTail(row.member, "*东") && store.saveTail(other, "*西"))
        bind(h, row) // Also primes the real title installer’s room-role cache.
        expect(spans(row, "MemberTitleBadgeSpan").size == 1 && row.view.text.contains("*东"),
            "First member has both decorations before recycling")
        bind(h, row, other) // No settings change, second holder, or delayed replay.
        if (spans(row, "MemberTitleBadgeSpan").isEmpty()) {
            expect(row.view.text.contains("*西"), "Only the title is lost when the same holder changes member")
            bind(h, row, other)
            expect(spans(row, "MemberTitleBadgeSpan").size == 1, "Second bind of the same identity restores the missing title")
            error("recycled nickname loses its group title on first bind and restores it on the second")
        }
        repeat(40) { round ->
            val first = round % 2 == 0
            bind(h, row, if (first) row.member else other)
            val expected = if (first) "*东" else "*西"
            val obsolete = if (first) "*西" else "*东"
            expect(spans(row, "MemberTitleBadgeSpan").size == 1 && clicks(row).size == 1
                    && spans(row, "RealNameTailSpan").size == 3 && row.view.text.contains(expected)
                    && !row.view.text.contains(obsolete) && hasNativeMarker(row),
                "Both decorators must show only the new member on every first recycled bind")
        }
        row.chat.room = "alternate@im.chatroom"
        bind(h, row, other)
        expect(spans(row, "MemberTitleBadgeSpan").size == 1 && row.view.text.contains("*西"),
            "Changing room with the same member ID also retires the old surface identity")
        row.chat.component.e = false
        bind(h, row)
        expect(row.view.visibility == View.GONE && row.view.text.toString() == "Native nickname",
            "Disabled native nickname keeps recycled rows hidden and clears both decorators")
        row.chat.component.e = true
        bind(h, row)
        expect(spans(row, "MemberTitleBadgeSpan").size == 1 && row.view.text.contains("*东"),
            "First native bind after re-enable restores both decorators")
        row.chat.room = "wxid_fixture_private"
        bind(h, row)
        expect(row.view.text.toString() == "Native nickname" && clicks(row).isEmpty() && row.view.maxWidth == 240,
            "Recycled private chat row does not inherit group text, editor, or width")
        disabled(h, M.ENABLED.id(), T.ENABLED.id(), W.ENABLED.id())
        h.assertRuntimeReleased(M.ID)
        h.assertRuntimeReleased(W.ID)
        assertTailReleased(h)
        expect(h.errors.isEmpty(), "No hidden shared binder or cleanup errors: ${h.errors}")
    }
    println("PASS group-title/real-tail recycled nickname: 80 alternating first binds, two enable orders, room/visibility/private transitions")
}
