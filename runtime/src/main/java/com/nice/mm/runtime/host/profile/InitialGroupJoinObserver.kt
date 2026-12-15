package com.nice.mm.runtime.host.profile

import com.nice.mm.core.feature.FeatureContext
import java.util.WeakHashMap

/** Passive observer for the verified ordinary create-chatroom protocol (119), never add-member. */
internal class InitialGroupJoinObserver(private val resources: ProfileResources) {
    lateinit var context: FeatureContext
    lateinit var recovery: JoinTimeRecovery

    private data class Request(val account: String, val selected: Set<String>)

    private val requests = WeakHashMap<Any, String>()
    private lateinit var captures: com.nice.mm.core.lifecycle.BudgetCache<String, Request>
    private val retainedKeys = mutableSetOf<String>()
    private var nextCapture = 0L

    private var open = false

    fun start(loader: ClassLoader?, accept: (String, String, Set<String>) -> Unit) {
        if (open || loader == null) return
        try {
            captures = context.cache()
            context.requireHostCapability(com.nice.mm.core.host.HostCapability.PROFILE_EXTENSION)
            val type = loader.loadClass(if (context.hostProfile() == com.nice.mm.core.host.HostProfile.V8080_3220) "tn.p" else "qn.o")
            val dispatch =
                ProfileReflection.findDeclaredMethod(
                        type,
                        "doScene",
                        loader.loadClass("com.tencent.mm.network.s"),
                        loader.loadClass("com.tencent.mm.modelbase.u0"),
                    )
                    ?.takeIf { it.returnType == Int::class.javaPrimitiveType }
                    ?: error("Create-chatroom dispatch unavailable")
            val end =
                ProfileReflection.findDeclaredMethod(
                        type,
                        "onGYNetEnd",
                        Int::class.javaPrimitiveType!!,
                        Int::class.javaPrimitiveType!!,
                        Int::class.javaPrimitiveType!!,
                        String::class.java,
                        loader.loadClass("com.tencent.mm.network.y0"),
                        ByteArray::class.java,
                    )
                    ?.takeIf { it.returnType == Void.TYPE }
                    ?: error("Create-chatroom callback unavailable")
            context.modify(dispatch) { p ->
                runCatching {
                        val account = recovery.accountKey(loader)
                        val request = field(field(field(p.receiver()!!, "e"), "a"), "a")
                        val items = field(request, "f") as Collection<*>
                        check(items.size <= 5000)
                        val selected =
                            items
                                .mapNotNull { it?.let { item -> text(loader, field(item, "d")) } }
                                .filter { it.isNotBlank() && it.length <= 80 && it != account }
                                .toSet()
                        synchronized(this@InitialGroupJoinObserver) {
                            // Drop captures whose weak scene was collected before a callback.
                            val live = requests.values.toSet()
                            (retainedKeys - live).forEach {
                                captures.remove(it)
                                retainedKeys.remove(it)
                            }
                            if (
                                open &&
                                    account.isNotBlank() &&
                                    selected.isNotEmpty() &&
                                    requests.size < 32
                            ) {
                                val key = (++nextCapture).toString()
                                val receiver = p.receiver()!!
                                requests.remove(receiver)?.let {
                                    captures.remove(it)
                                    retainedKeys.remove(it)
                                }
                                captures.put(
                                    key,
                                    Request(account, selected),
                                    256L + selected.sumOf { profileTextBytes(it) + 64 },
                                )
                                retainedKeys.add(key)
                                requests[receiver] = key
                            }
                        }
                    }
                    .onFailure { resources.report(it) }
                p.proceed()
            }
            context.modify(end) { p ->
                val result = p.proceed()
                val request =
                    synchronized(this@InitialGroupJoinObserver) {
                        requests.remove(p.receiver()!!)?.let { key ->
                            retainedKeys.remove(key)
                            val request = captures.get(key)
                            captures.remove(key)
                            request.takeIf { open }
                        }
                    }
                if (request == null) return@modify result
                if (
                    p.argument(1) != 0 ||
                        p.argument(2) != 0 ||
                        request.account != recovery.accountKey(loader)
                )
                    return@modify result
                runCatching {
                        val responseHolder = field(field(p.receiver()!!, "e"), "b")
                        if (call(responseHolder, "getRetCode") != 0) return@runCatching
                        val response = field(responseHolder, "a")
                        val group = text(loader, field(response, "i"))
                        if (
                            !group.endsWith("@chatroom") ||
                                (field(response, "g") as Number).toInt() <= 0
                        )
                            return@runCatching
                        val items = field(response, "h") as Collection<*>
                        check(items.size <= 5000)
                        val joined =
                            items
                                .mapNotNull { item ->
                                    if (item == null || (field(item, "e") as Number).toInt() != 0)
                                        null
                                    else text(loader, field(item, "d"))
                                }
                                .toSet()
                                .intersect(request.selected)
                        if (joined.isNotEmpty()) accept(request.account, group, joined)
                    }
                    .onFailure { resources.report(it) }
                result
            }
            open = true
        } catch (error: Throwable) {
            close()
            throw error
        }
    }

    @Synchronized
    fun close() {
        open = false
        requests.clear()
        retainedKeys.clear()
        if (::captures.isInitialized) captures.close()
    }

    private fun field(value: Any, name: String): Any =
        ProfileReflection.readField(value, name) ?: error("Missing ${value.javaClass.name}.$name")

    private fun call(value: Any, name: String): Any? =
        ProfileReflection.invokeOrThrow(
            ProfileReflection.findCompatibleMethod(value.javaClass, name) ?: error("Missing $name"),
            value,
        )

    private fun text(loader: ClassLoader, value: Any): String {
        val method =
            ProfileReflection.findCompatibleMethod(loader.loadClass(if (context.hostProfile() == com.nice.mm.core.host.HostProfile.V8080_3220) "sa1.j1" else "x91.j1"), "g", value)
                ?: error("Missing native string decoder")
        return ProfileReflection.invokeOrThrow(method, null, value) as? String ?: ""
    }
}
