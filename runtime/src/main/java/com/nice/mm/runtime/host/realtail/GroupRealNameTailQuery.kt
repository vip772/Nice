package com.nice.mm.runtime.host.realtail

import android.os.SystemClock
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.realtail.GroupRealNameTailRules
import com.nice.mm.core.realtail.GroupRealNameTailScheduler
import java.lang.reflect.Modifier

/** One serial beforetransfer request, sharing only its exact response Hook with profile queries. */
internal class GroupRealNameTailQuery(
    private val feature: FeatureContext,
    loader: ClassLoader,
    private val sameAccount: () -> Boolean,
    private val generation: () -> Long = { 0L },
) : AutoCloseable {
    private data class Request(val scene: Any, val at: Long, val generation: Long, val completion: GroupRealNameTailScheduler.Completion)
    private val modern = feature.hostProfile() == HostProfile.V8080_3220
    private val type = Class.forName("com.tencent.mm.plugin.remittance.model.i", false, loader)
    private val sceneType = Class.forName(if (modern) "com.tencent.mm.modelbase.n1" else "com.tencent.mm.modelbase.m1", false, loader)
    private val queueType = Class.forName(if (modern) "com.tencent.mm.modelbase.s1" else "com.tencent.mm.modelbase.r1", false, loader)
    private val constructor = type.getDeclaredConstructor(String::class.java, String::class.java).apply { isAccessible = true }
    private val queue = Class.forName(if (modern) "zp0.j1" else "gp0.j1", false, loader).getDeclaredMethod("e").apply { isAccessible = true }
    private val send = queueType.getDeclaredMethod("h", sceneType, Int::class.javaPrimitiveType).apply { isAccessible = true }
    private val cancel = queueType.getDeclaredMethod("d", sceneType).apply { isAccessible = true }
    private val response = HostReflection.findField(type, "r")
    private val name = HostReflection.findField(response.type, "f").also { require(it.type == String::class.java) }
    private val lock = Any()
    private var pending: Request? = null
    @Volatile private var closed = false

    init {
        require(sceneType.isAssignableFrom(type) && queue.returnType == queueType && Modifier.isStatic(queue.modifiers)
            && send.returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(send.modifiers))
        val callback = type.getDeclaredMethod("H", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, String::class.java, Class.forName("com.tencent.mm.network.y0", false, loader), ByteArray::class.java)
        require(!Modifier.isStatic(callback.modifiers) && callback.returnType == Void.TYPE)
        callback.isAccessible = true
        feature.modify(callback) { call ->
            val result = call.proceed()
            try {
                val request = synchronized(lock) { pending?.takeIf { it.scene === call.receiver() }?.also { pending = null } }
                if (!closed && feature.isActive && request != null && request.generation == generation() && sameAccount()) {
                    // Only protobuf field 4 (scene.r.f); never scan response Strings looking for names.
                    val raw = response.get(request.scene)?.let { name.get(it) as? String }.orEmpty()
                    request.completion.complete(GroupRealNameTailRules.normalizeMaskedName(raw))
                }
            } catch (failure: Exception) { feature.report(failure) }
            result
        }
    }
    fun start(room: String, member: String, completion: GroupRealNameTailScheduler.Completion): Boolean {
        if (closed || !feature.isActive || !GroupRealNameTailRules.isSupportedQueryId(member) || !sameAccount()) return false
        expire()
        val next = Request(constructor.newInstance(member, room), SystemClock.elapsedRealtime(), generation(), completion)
        synchronized(lock) {
            if (closed || pending != null) return false
            pending = next
        }
        var sent = false
        try {
            val current = HostReflection.invoke(queue, null) ?: return false
            sent = HostReflection.invoke(send, current, next.scene, 0) == true
            return sent
        } finally { if (!sent) synchronized(lock) { if (pending === next) pending = null } }
    }
    fun expire() {
        val old = synchronized(lock) { pending?.takeIf { SystemClock.elapsedRealtime() - it.at >= 12_000L } } ?: return
        cancel(old)
    }
    private fun cancel(request: Request) {
        val current = HostReflection.invoke(queue, null) ?: error("Real-name queue unavailable")
        HostReflection.invoke(cancel, current, request.scene)
        synchronized(lock) { if (pending === request) pending = null }
    }
    fun reset() {
        synchronized(lock) { pending }?.let { cancel(it) }
    }
    override fun close() {
        closed = true
        synchronized(lock) { pending }?.let { cancel(it) }
    }
    fun cleanupComplete(): Boolean = closed && synchronized(lock) { pending == null }
}
