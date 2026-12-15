package com.nice.mm.runtime.host.forward

import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.host.MethodDescriptor
import com.nice.mm.runtime.host.HostEnvironment
import java.lang.reflect.Method

/** Profile-selected exact declarations; no independent DEX bridge or cache lifetime. */
internal class ForwardTargets(@Suppress("UNUSED_PARAMETER") context: com.nice.mm.core.feature.FeatureContext,
    private val loader: ClassLoader) {
    fun type(name: String): Class<*> = Class.forName(name, false, loader)
    fun method(owner: String, name: String, returns: Class<*>, vararg args: Class<*>): Method =
        HostReflection.findMethod(type(owner), name, *args).apply { check(returnType == returns) }
    fun exact(descriptor: String): Method {
        HostEnvironment.requireWorker()
        return MethodDescriptor.resolve(descriptor, loader).apply {
            check(!java.lang.reflect.Modifier.isAbstract(modifiers))
            isAccessible = true
        }
    }
}
