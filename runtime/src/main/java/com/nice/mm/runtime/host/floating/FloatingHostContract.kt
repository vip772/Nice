package com.nice.mm.runtime.host.floating

import com.nice.mm.core.host.HostProfile

/** Exact APK declarations and resource roles. Geometry and restoration are shared across builds. */
internal data class FloatingHostContract(
    val tipsCount: String,
    val footerFastPaths: Map<String, String>,
    val announcementCard: Int,
    val announcementIcon: Int,
    val announcementText: Int,
    val announcementArrow: Int,
    val tipsBody: Int,
    val backUnread: Int,
    val inputContainer: Int,
    val editorFill: Int,
    val fragmentEnter: String,
    val activityFragment: String,
    val iconOwner: String,
) {
    companion object {
        fun forProfile(profile: HostProfile): FloatingHostContract {
            val modern = when (profile) {
                HostProfile.V8078_3180 -> false
                HostProfile.V8080_3220 -> true
                else -> error("Unsupported floating host profile")
            }
            val footer = "Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->"
            return FloatingHostContract(
                "Lcom/tencent/mm/ui/tipsbar/n;->${if (modern) "E" else "F"}()I",
                mapOf(
                    "refresh" to footer + if (modern) "r1(I)V" else "C1(I)V",
                    "switch" to footer + if (modern) "f2(IZI)V" else "s2(IZI)V",
                    "config" to footer + "Q(IZI)V",
                    "keyboard" to footer + if (modern) "a2()V" else "n2()V",
                    "scroll" to "Lcom/tencent/mm/pluginsdk/ui/chat/ChattingScrollLayout;->${if (modern) "c" else "b"}(IZII)V",
                    "fullscreen" to "Lcom/tencent/mm/pluginsdk/ui/chat/${if (modern) "t8" else "b9"};->v()V",
                    "drag" to "L${if (modern) "gw5" else "lv5"}/f0;->b(III)V",
                ),
                if (modern) 0x7f0a0f71 else 0x7f0a0f6a,
                if (modern) 0x7f0a0217 else 0x7f0a021c,
                if (modern) 0x7f0a0215 else 0x7f0a021a,
                if (modern) 0x7f0a59a1 else 0x7f0a5ac8,
                if (modern) 0x7f0a3e8c else 0x7f0a3ee3,
                if (modern) 0x7f0a6d8c else 0x7f0a6ec8,
                if (modern) 0x7f0a0f9b else 0x7f0a0f94,
                if (modern) 0x7f0a1c3e else 0x7f0a1c39,
                if (modern) "Z0" else "a1",
                if (modern) "M7" else "o7",
                if (modern) "af5.a" else "ke5.a",
            )
        }
    }
}
