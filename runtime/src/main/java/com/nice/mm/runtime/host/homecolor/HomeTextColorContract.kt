package com.nice.mm.runtime.host.homecolor

import com.nice.mm.core.host.HostProfile

/** Exact native homepage owners; the renderer and its bounded state remain profile independent. */
internal data class HomeTextColorContract(
    val conversation: String,
    val binder: String,
    val holder: String,
    val item: String,
    val message: String,
    val factory: String
) {
    companion object {
        fun forProfile(profile: HostProfile) = when (profile) {
            HostProfile.V8078_3180 -> HomeTextColorContract("com.tencent.mm.ui.conversation.o2",
                "jo5.i0", "jo5.s", "jo5.z", "com.tencent.mm.storage.k4", "com.tencent.mm.ui.gd")
            HostProfile.V8080_3220 -> HomeTextColorContract("cp5.a1",
                "cp5.j0", "cp5.s", "cp5.a0", "com.tencent.mm.storage.l4", "com.tencent.mm.ui.kd")
            else -> error("Unsupported homepage text colour profile")
        }
    }
}
