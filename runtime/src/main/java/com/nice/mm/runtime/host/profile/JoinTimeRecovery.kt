package com.nice.mm.runtime.host.profile

import android.os.SystemClock
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import com.nice.mm.core.lifecycle.DeferredCleanup
import java.util.IdentityHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Source full-detail protocol; only owned scene identities bypass native processing. */
class JoinTimeRecovery(
    private val context: FeatureContext,
    private val resources: ProfileResources,
) : DeferredCleanup {
    private data class Result(
        val times: Map<String, Long>,
        val at: Long,
        val succeeded: Boolean = false,
    )

    private class Request(val account: String, val group: String, val epoch: Long, val queue: Any) {
        val done = CountDownLatch(1)
    }

    private val lock = Any()
    private val pending = IdentityHashMap<Any, Request>()
    private val cache =
        ProfileCache<String, Result>(context, 32) { k, v ->
            profileTextBytes(k) + profileTimesBytes(v.times)
        }
    private var hook: AutoCloseable? = null
    private var installing = false
    private var epoch = 0L
    private var account = ""
    private val modern = context.hostProfile() == com.nice.mm.core.host.HostProfile.V8080_3220
    @Volatile private var enabled = false

    fun open() {
        enabled = true
    }

    fun accountKey(loader: ClassLoader?): String =
        try {
            if (loader == null) "" else static(loader, if (modern) "w41.z1" else "b41.y1", "u") as? String ?: ""
        } catch (_: Throwable) {
            ""
        }

    private fun ensureHook(type: Class<*>, loader: ClassLoader) {
        synchronized(lock) {
            check(enabled && resources.isActive)
            if (hook != null) return
            check(!installing)
            installing = true
        }
        try {
            val method =
                ProfileReflection.findDeclaredMethod(
                    type,
                    "onGYNetEnd",
                    Int::class.javaPrimitiveType!!,
                    Int::class.javaPrimitiveType!!,
                    Int::class.javaPrimitiveType!!,
                    String::class.java,
                    loader.loadClass("com.tencent.mm.network.y0"),
                    ByteArray::class.java,
                ) ?: error("Callback unavailable")
            val installed =
                context.exclusiveModification(method) { call ->
                    if (receive(call)) null else call.proceed()
                }
            synchronized(lock) { hook = installed }
        } finally {
            synchronized(lock) { installing = false }
        }
    }

    private fun releaseIdleHook() {
        val previous =
            synchronized(lock) { if (pending.isEmpty() && !installing) hook else null } ?: return
        previous.close()
        synchronized(lock) { if (hook === previous) hook = null }
    }

    private fun cancel(scene: Any, request: Request) {
        try {
            call(request.queue, "d", scene)
            synchronized(lock) { pending.remove(scene) }
        } finally {
            request.done.countDown()
        }
    }

    private fun field(value: Any, name: String): Any =
        ProfileReflection.readField(value, name) ?: error("Missing field")

    private fun call(value: Any, name: String, vararg args: Any?): Any? =
        ProfileReflection.invokeOrThrow(
            ProfileReflection.findCompatibleMethod(value.javaClass, name, *args)
                ?: error("Missing method"),
            value,
            *args,
        )

    private fun static(loader: ClassLoader, type: String, name: String, vararg args: Any?): Any? =
        ProfileReflection.invokeOrThrow(
            ProfileReflection.findCompatibleMethod(loader.loadClass(type), name, *args)
                ?: error("Missing static method"),
            null,
            *args,
        )

    /** Worker only. Source cooldowns: success 5min, failure 15s; wait at most 8s. */
    fun read(loader: ClassLoader?, group: String): Map<String, Long> {
        if (loader == null || !group.endsWith("@chatroom") || !resources.isActive || !enabled)
            return emptyMap()
        var scene: Any? = null
        var request: Request? = null
        try {
            val self = accountKey(loader)
            if (self.isBlank()) return emptyMap()
            val old =
                synchronized(lock) {
                    if (!enabled) return emptyMap()
                    if (account != self) {
                        epoch++
                        account = self
                        cache.clear()
                        pending.entries.map { it.key to it.value }
                    } else emptyList()
                }
            old.forEach { (owned, value) -> cancel(owned, value) }
            synchronized(lock) {
                val previous = cache[group]
                val delay = if (previous?.succeeded == true) 300_000L else 15_000L
                if (previous != null && SystemClock.elapsedRealtime() - previous.at < delay)
                    return previous.times
                if (pending.size >= 2 || pending.values.any { it.group == group })
                    return previous?.times ?: emptyMap()
            }
            val type = loader.loadClass(if (modern) "tn.x" else "qn.w")
            ensureHook(type, loader)
            val owned =
                (ProfileReflection.findConstructor(
                        type,
                        String::class.java,
                        Int::class.javaPrimitiveType!!,
                    ) ?: error("Scene unavailable"))
                    .newInstance(group, 0)
            scene = owned
            val body = field(field(field(owned, "d"), "a"), "a")
            check(
                ProfileReflection.writeField(body, "e", 0) &&
                    (field(body, "e") as Number).toInt() == 0
            )
            val queue = field(static(loader, if (modern) "zp0.j1" else "gp0.j1", "q") ?: error("Kernel unavailable"), "b")
            val current =
                synchronized(lock) {
                    check(enabled && resources.isActive)
                    Request(self, group, epoch, queue).also {
                        pending[owned] = it
                        cache[group] =
                            Result(cache[group]?.times ?: emptyMap(), SystemClock.elapsedRealtime())
                    }
                }
            request = current
            if (enabled && resources.isActive) check(call(queue, "g", owned) == true)
            current.done.await(8, TimeUnit.SECONDS)
            return synchronized(lock) {
                if (enabled && current.epoch == epoch && current.account == account)
                    cache[group]?.times ?: emptyMap()
                else emptyMap()
            }
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (failure: Throwable) {
            resources.report(failure)
        } finally {
            val owned = scene
            val current = request
            if (
                owned != null &&
                    current != null &&
                    synchronized(lock) { pending[owned] === current }
            )
                try {
                    cancel(owned, current)
                } catch (failure: Throwable) {
                    resources.report(failure)
                }
            try {
                releaseIdleHook()
            } catch (failure: Throwable) {
                resources.report(failure)
            }
        }
        return emptyMap()
    }

    private fun receive(invocation: FeatureInvocation): Boolean {
        val owned = invocation.receiver() ?: return false
        val request = synchronized(lock) { pending[owned] } ?: return false
        try {
            if (invocation.argument(1) == 0 && invocation.argument(2) == 0) {
                val response = field(field(field(owned, "d"), "b"), "a")
                val rows = field(field(response, "f"), "e") as Collection<*>
                check(rows.size <= 5000)
                val times = mutableMapOf<String, Long>()
                val now = System.currentTimeMillis() / 1000 + 86400
                for (row in rows) {
                    if (row == null) continue
                    val id = field(row, "d") as String
                    val seconds = (field(row, "v") as Number).toLong() and 0xffffffffL
                    if (id.isNotBlank() && id.length <= 512 && seconds in 946684800L..now)
                        times[id] = seconds * 1000
                }
                synchronized(lock) {
                    if (
                        enabled &&
                            resources.isActive &&
                            request.epoch == epoch &&
                            account == request.account &&
                            request.account == accountKey(owned.javaClass.classLoader)
                    ) {
                        val merged = cache[request.group]?.times.orEmpty().toMutableMap()
                        merged.putAll(times)
                        cache[request.group] = Result(merged, SystemClock.elapsedRealtime(), true)
                    }
                }
            }
        } catch (failure: Throwable) {
            resources.report(failure)
        } finally {
            try {
                call(
                    field(owned, "e"),
                    "onSceneEnd",
                    invocation.argument(1),
                    invocation.argument(2),
                    invocation.argument(3),
                    owned,
                )
            } catch (failure: Throwable) {
                resources.report(failure)
            }
            synchronized(lock) { pending.remove(owned) }
            request.done.countDown()
        }
        return true
    }

    override fun close() {
        val old =
            synchronized(lock) {
                enabled = false
                epoch++
                cache.clear()
                account = ""
                pending.entries.map { it.key to it.value }
            }
        var failure: Throwable? = null
        old.forEach { (scene, request) ->
            try {
                cancel(scene, request)
            } catch (error: Throwable) {
                failure = error
            }
        }
        try {
            releaseIdleHook()
        } catch (error: Throwable) {
            failure = error
        }
        failure?.let { throw it }
    }

    override fun cleanupComplete(): Boolean =
        synchronized(lock) { !installing && hook == null && pending.isEmpty() }
}
