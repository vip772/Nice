package com.nice.mm.runtime.host.grouprename

import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostReflection
import com.nice.mm.runtime.host.HostEnvironment
import java.lang.reflect.Modifier

/** Source insertSystemMessage uses WeChat's own clock, so no override/stamp Hook is needed. */
internal class GroupRenameNotices(private val feature: FeatureContext, loader: ClassLoader) {
    private val modern = feature.requireHostCapability(com.nice.mm.core.host.HostCapability.GROUP_RENAME_MONITOR) ==
        com.nice.mm.core.host.HostProfile.V8080_3220
    private val owner = Class.forName(if (modern) "zx3.l" else "xw3.l", false, loader)
    private val provider = Class.forName(if (modern) "zx3.n" else "xw3.n", false, loader)
    private val instance = provider.getDeclaredField("e")
    private val get = provider.getDeclaredMethod("get")
    private val insert = owner.getDeclaredMethod("a", String::class.java, String::class.java, String::class.java)
    init {
        check(Modifier.isStatic(instance.modifiers) && insert.returnType == Void.TYPE && !Modifier.isStatic(insert.modifiers))
        instance.isAccessible = true; get.isAccessible = true; insert.isAccessible = true
    }
    fun insert(room: String, content: String, current: () -> Boolean) {
        HostEnvironment.requireWorker()
        if (!feature.isActive || !current()) return
        val receiver = HostReflection.invoke(get, instance.get(null))
        check(owner.isInstance(receiver)) { "Rename local message service unavailable" }
        if (feature.isActive && current()) HostReflection.invoke(insert, receiver, room, content, "")
    }
}
