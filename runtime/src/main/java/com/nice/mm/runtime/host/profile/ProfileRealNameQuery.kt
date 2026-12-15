package com.nice.mm.runtime.host.profile

import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.DexQuery
import java.util.WeakHashMap

/** The source beforetransfer request/response contract, bound to the verified 3180 class. */
internal class ProfileRealNameQuery(
    private val context: FeatureContext,
    private val resources: ProfileResources,
    private val loader: ClassLoader,
    private val targets: ProfileTargets,
) : com.nice.mm.core.lifecycle.DeferredCleanup {
    private data class Request(val at: Long, val callback: (String) -> Unit)

    private val pending = WeakHashMap<Any, Request>()
    private val modern = context.hostProfile() == com.nice.mm.core.host.HostProfile.V8080_3220
    private val type =
        if (modern) Class.forName("com.tencent.mm.plugin.remittance.model.i", false, loader) else runCatching {
                targets
                    .locate(
                        DexQuery(
                            "profile_extension.beforetransfer",
                            1,
                            listOf("/cgi-bin/mmpay-bin/beforetransfer"),
                            "",
                            "java.lang.String",
                            emptyList(),
                            0,
                        )
                    )
                    .declaringClass
            }
            .getOrElse { Class.forName("com.tencent.mm.plugin.remittance.model.i", false, loader) }
    private val account =
        loader.loadClass(if (modern) "w41.z1" else "b41.y1").getDeclaredMethod("u").apply { isAccessible = true }
    private val initialAccount = ProfileReflection.invokeOrThrow(account, null) as? String ?: ""

    private fun sameAccount(): Boolean {
        if (
            initialAccount.isBlank() ||
                initialAccount != ProfileReflection.invokeOrThrow(account, null)
        ) {
            context.requestReinstallation()
            return false
        }
        return true
    }

    private val constructor =
        type.getDeclaredConstructor(String::class.java, String::class.java).apply {
            isAccessible = true
        }
    private val queueType = Class.forName(if (modern) "com.tencent.mm.modelbase.s1" else "com.tencent.mm.modelbase.r1", false, loader)
    private val sceneType = Class.forName(if (modern) "com.tencent.mm.modelbase.n1" else "com.tencent.mm.modelbase.m1", false, loader)
    private val queue =
        Class.forName(if (modern) "zp0.j1" else "gp0.j1", false, loader).getDeclaredMethod("e").apply { isAccessible = true }
    private val send =
        queueType.getDeclaredMethod("h", sceneType, Int::class.javaPrimitiveType).apply {
            isAccessible = true
        }
    private val cancel = queueType.getDeclaredMethod("d", sceneType).apply { isAccessible = true }
    @Volatile private var closed = false
    @Volatile private var cleaned = false
    private var cleanupScheduled = false

    init {
        check(
            sceneType.isAssignableFrom(type) &&
                queue.returnType == queueType &&
                send.returnType == Boolean::class.javaPrimitiveType
        )
        val callback =
            ProfileReflection.declaredMethods(type).single { method ->
                method.parameterTypes.contentEquals(
                    arrayOf(
                        Int::class.javaPrimitiveType,
                        Int::class.javaPrimitiveType,
                        Int::class.javaPrimitiveType,
                        String::class.java,
                        loader.loadClass("com.tencent.mm.network.y0"),
                        ByteArray::class.java,
                    )
                ) && method.returnType == Void.TYPE
            }
        context.modify(callback) { call ->
            val result = call.proceed()
            val action = synchronized(pending) { pending.remove(call.receiver()) }
            if (!closed && resources.isActive && action != null)
                try {
                    if (!sameAccount()) return@modify result
                    val response = call.receiver()?.let { ProfileReflection.readField(it, "r") }
                    val masked =
                        response?.let { ProfileReflection.readField(it, "f") as? String }.orEmpty()
                    action.callback(RealNameRules.normalizeMaskedName(masked))
                } catch (failure: Throwable) {
                    resources.report(failure)
                }
            result
        }
    }

    fun query(id: String, group: String, callback: (String) -> Unit): Boolean {
        if (
            closed || !resources.isActive || !RealNameRules.isSupportedQueryId(id) || !sameAccount()
        )
            return false
        val expired =
            synchronized(pending) {
                val now = android.os.SystemClock.elapsedRealtime()
                pending.entries.filter { now - it.value.at >= 20_000L }.map { it.key }
            }
        expired.forEach { scene ->
            val current = ProfileReflection.invokeOrThrow(queue, null) ?: return false
            ProfileReflection.invokeOrThrow(cancel, current, scene)
            synchronized(pending) { pending.remove(scene) }
        }
        val scene = constructor.newInstance(id, group)
        synchronized(pending) {
            if (closed || pending.size >= 8) return false
            pending[scene] = Request(android.os.SystemClock.elapsedRealtime(), callback)
        }
        var sent = false
        try {
            val current = ProfileReflection.invokeOrThrow(queue, null) ?: return false
            sent = ProfileReflection.invokeOrThrow(send, current, scene, 0) == true
            return sent
        } finally {
            if (!sent) synchronized(pending) { pending.remove(scene) }
        }
    }

    override fun close() {
        closed = true
        synchronized(pending) {
            if (cleaned || cleanupScheduled) return
            cleanupScheduled = true
        }
        try {
            resources.cleanup("real-query-cleanup") {
                try {
                    val scenes = synchronized(pending) { pending.keys.toList() }
                    scenes.forEach { scene ->
                        try {
                            val current =
                                ProfileReflection.invokeOrThrow(queue, null)
                                    ?: error("Profile query queue unavailable")
                            ProfileReflection.invokeOrThrow(cancel, current, scene)
                            synchronized(pending) { pending.remove(scene) }
                        } catch (failure: Throwable) {
                            resources.report(failure)
                        }
                    }
                    cleaned = synchronized(pending) { pending.isEmpty() }
                } finally {
                    synchronized(pending) { cleanupScheduled = false }
                }
            }
        } catch (failure: Throwable) {
            synchronized(pending) { cleanupScheduled = false }
            throw failure
        }
    }

    override fun cleanupComplete() = cleaned
}

internal object RealNameRules {
    fun isValidWxid(value: String?): Boolean = WeChatIdRules.isLikelyContactId(value)

    fun isSupportedQueryId(value: String?): Boolean =
        isValidWxid(value) && !value.orEmpty().trim().endsWith("@openim", ignoreCase = true)

    fun normalizeMaskedName(rawName: String?): String {
        val value = rawName?.trim().orEmpty()
        if (value.isEmpty() || value.length > 64) return ""
        if (value.all { it in '0'..'9' }) return ""
        if (value.contains('@') || value.contains('\n') || value.contains('\r')) return ""
        if (
            value.startsWith("http://", ignoreCase = true) ||
                value.startsWith("https://", ignoreCase = true) ||
                value.startsWith("wxid_", ignoreCase = true) ||
                HEX_IDENTIFIER.matches(value)
        )
            return ""
        return value
    }

    private val HEX_IDENTIFIER = Regex("[0-9a-fA-F]{24,64}")
}
