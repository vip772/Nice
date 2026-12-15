package com.nice.mm.runtime.host.realtail

import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.DexLocator
import com.nice.mm.core.host.DexQuery
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import com.nice.mm.runtime.host.HostEnvironment
import java.lang.reflect.Modifier

/**
 * Worker-only handoff to the selected GetContactService. Its native timer builds
 * /cgi-bin/micromsg-bin/getcontact, type 182, and owns the request and contact update.
 * The caller owns missing-profile checks, cooldowns, account guards and refresh tasks.
 *
 * No scene or service receiver escapes a request. Closing prevents further handoffs;
 * already accepted host work remains owned by the native service, including its timer.
 * A separate String-constructor scene is not assumed: the available 3180 DEX evidence
 * uses the native batch builder instead of the source port's optional scene fallback.
 */
internal class GroupRealNameTailProfilePrefetcher(
    private val context: FeatureContext,
    loader: ClassLoader,
    dex: DexLocator,
) : AutoCloseable {
    private val serviceType: Class<*>
    private val serviceGetter: java.lang.reflect.Method
    private val serviceAdd: java.lang.reflect.Method
    private val contractAdd: java.lang.reflect.Method
    @Volatile private var closed = false

    init {
        HostEnvironment.requireWorker()
        val modern = context.hostProfile() == HostProfile.V8080_3220
        val implementation = if (modern) "w41.o7" else "b41.n7"
        serviceType = Class.forName(if (modern) "w41.t8" else "b41.s8", false, loader)
        serviceGetter =
            Class.forName(if (modern) "w41.r8" else "b41.q8", false, loader).getDeclaredMethod("a").apply {
                isAccessible = true
            }
        serviceAdd =
            dex.locate(
                DexQuery(
                    "real_name_tail.contact_service",
                    1,
                    listOf("[addContact] has consume"),
                    implementation,
                    "void",
                    listOf("java.lang.String", "java.lang.String", "int"),
                    Modifier.PUBLIC,
                ),
                "L${implementation.replace('.', '/')};->a(Ljava/lang/String;Ljava/lang/String;I)V",
            )
        contractAdd =
            serviceType.getDeclaredMethod(
                "a", String::class.java, String::class.java, Integer.TYPE,
            ).apply { isAccessible = true }
        check(
            Modifier.isStatic(serviceGetter.modifiers) &&
                serviceGetter.returnType == serviceType &&
                serviceType.isAssignableFrom(serviceAdd.declaringClass) &&
                !Modifier.isStatic(serviceAdd.modifiers) &&
                contractAdd.returnType == Void.TYPE &&
                !Modifier.isStatic(contractAdd.modifiers)
        ) { "Real-name contact service signature" }
    }

    /** True means the native service accepted the invocation, not a completed profile. */
    @Synchronized
    fun request(member: String): Boolean {
        HostEnvironment.requireWorker()
        if (closed || !context.isActive || member.isBlank() || member.length > 512) return false
        val service = HostReflection.invoke(serviceGetter, null) ?: return false
        if (closed || !context.isActive) return false
        check(serviceType.isInstance(service)) { "Real-name contact service receiver" }
        val target = if (serviceAdd.declaringClass.isInstance(service)) serviceAdd else contractAdd
        // Never retry a host exception: the service may have accepted work before throwing.
        HostReflection.invoke(target, service, member, "", 0)
        return true
    }

    @Synchronized
    override fun close() {
        closed = true
    }
}
