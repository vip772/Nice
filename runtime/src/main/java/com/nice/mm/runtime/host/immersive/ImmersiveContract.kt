package com.nice.mm.runtime.host.immersive

import com.nice.mm.core.host.HostProfile

/** Native endpoint differences, selected only from the already verified build profile. */
internal class ImmersiveContract(profile: HostProfile) {
    val v8080 = when (profile) {
        HostProfile.V8080_3220 -> true
        HostProfile.V8078_3180 -> false
        else -> error("Immersive host profile unavailable")
    }
    val enter = if (v8080) "Z0" else "a1"
    val exit = if (v8080) "b1" else "c1"
    val backgroundComponent = if (v8080) "a3" else "v2"
    val discoverTask = if (v8080) "t5" else "v5"
    val scheduler = if (v8080) "u3" else "x3"
    val enqueue = if (v8080) "g" else "h"
    val meCreate = if (v8080) "A0" else "C0"
    val mainResume = if (v8080) "y0" else "B0"
    val homeColor = if (v8080) "t" else "q"
    val homeTitle = if (v8080) "z" else "w"
    val desktopFields = if (v8080) listOf("R", "G1", "K", "g") else listOf("P", "x0", "I", "g")
    val desktopInvalidate = if (v8080) listOf("w", "x", "s") else listOf("u", "v", "q")
    val desktopChrome = if (v8080) listOf("X1", "W1") else listOf("U1", "T1")
    val desktopDynamic = if (v8080) "s" else "q"
    val desktopList = if (v8080) "c" else "a"
    // SmileyPanelImpl.setTabBackground*, setPanelBackgroundColor and the inflated tab wrapper.
    // In 3220 p is the tab RecyclerView and l is the drag controller.
    val emojiTabBackground = if (v8080) "n" else "m"
    val emojiPanelBackground = if (v8080) "q" else "p"
    val emojiTabWrapper = if (v8080) "m" else "l"
    val chatReturn = if (v8080) "v" else "u"
    val chatVisibility = if (v8080) "t" else "s"
    val popEndClass = if (v8080) "wf" else "uf"
    val popEndOwner = if (v8080) "a" else "d"
    val darkModeClass = if (v8080) "ok" else "gk"

    // Corresponding ss.xml/t8.xml preserve these roles; only their native names change.
    fun resource(name: String) = if (v8080) when (name) {
        "ssr" -> "sup"
        "sub" -> "sw8"
        else -> name
    } else name
}
