package com.nice.mm.runtime.host.immersive

import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import java.lang.reflect.Executable
import java.lang.reflect.Member

/** Native API102 invocation adapter. No API82 runtime or compatibility bridge. */
internal class ImmersiveCall(private val call: FeatureInvocation, initial: Any? = null) {
    val thisObject
        get() = call.receiver()

    private var argumentSnapshot: Array<Any?>? = null
    fun argumentOrNull(index: Int): Any? {
        val snapshot = argumentSnapshot
        if (snapshot != null) return snapshot.getOrNull(index)
        return if (index in 0 until call.argumentCount()) call.argument(index) else null
    }

    val args: Array<Any?>
        get() =
            argumentSnapshot
                ?: Array<Any?>(call.argumentCount()) { call.argument(it) }
                    .also { argumentSnapshot = it }

    var result: Any? = initial
        set(value) {
            field = value
            shortCircuited = true
        }

    var shortCircuited = false
        private set

    private var extras: MutableMap<String, Any?>? = null

    fun setObjectExtra(key: String, value: Any?) {
        (extras ?: HashMap<String, Any?>().also { extras = it })[key] = value
    }

    fun getObjectExtra(key: String) = extras?.get(key)

    fun arguments() {
        argumentSnapshot?.let { values ->
            values.indices.forEach {
                if (values[it] !== call.argument(it)) call.argument(it, values[it])
            }
        }
    }

    fun hostResult(value: Any?) {
        result = value
        shortCircuited = false
    }
}

internal open class ImmersiveHook {
    open fun beforeHookedMethod(param: ImmersiveCall) = Unit

    open fun afterHookedMethod(param: ImmersiveCall) = Unit
}

/** One physical target per generation; preserve every source before/after phase on that target. */
internal class ImmersiveHooks(private val owner: FeatureContext) {
    private data class Observer(
        val callback: (ImmersiveCall) -> Unit,
        @Volatile var active: Boolean = true,
    )

    private data class Modifier(val callback: ImmersiveHook, @Volatile var active: Boolean = true)

    private class Target(val member: Executable) {
        var native: AutoCloseable? = null
        var modifying = false
        @Volatile var observers: List<Observer> = emptyList()
        @Volatile var modifiers: List<Modifier> = emptyList()
    }

    private val targets = LinkedHashMap<Executable, Target>()

    private fun invocation(target: Target, call: FeatureInvocation): Any? {
        if (!owner.isActive) return call.proceed()
        val parameter = ImmersiveCall(call)
        val modifiers = target.modifiers
        for (index in modifiers.indices) {
            val modifier = modifiers[index]
            if (modifier.active) modifier.callback.beforeHookedMethod(parameter)
        }
        parameter.arguments()
        var failure: Throwable? = null
        if (!parameter.shortCircuited) {
            try {
                parameter.hostResult(call.proceed())
            } catch (error: Throwable) {
                failure = error
            }
        }
        // Restoration phases run even when the host throws, exactly as in the source.
        for (index in modifiers.indices.reversed()) {
            val modifier = modifiers[index]
            if (modifier.active)
                runCatching { modifier.callback.afterHookedMethod(parameter) }.onFailure(owner::report)
        }
        failure?.let { throw it }
        val observers = target.observers
        for (index in observers.indices) {
            val observer = observers[index]
            if (observer.active) runCatching { observer.callback(parameter) }.onFailure(owner::report)
        }
        return parameter.result
    }

    @Synchronized
    fun hook(member: Member, hook: ImmersiveHook): AutoCloseable {
        check(owner.isActive)
        val executable = member as Executable
        val target =
            targets.getOrPut(executable) {
                check(targets.size < 128)
                Target(executable)
            }
        val modifier = Modifier(hook)
        if (!target.modifying) {
            // Remove only this adapter's prior observation before promoting its target.
            target.native?.close()
            target.native = null
            target.native = owner.exclusiveModification(executable) { invocation(target, it) }
            target.modifying = true
        }
        target.modifiers = target.modifiers + modifier
        return AutoCloseable { release(target, modifier, null) }
    }

    @Synchronized
    fun after(member: Member, action: (ImmersiveCall) -> Unit): AutoCloseable {
        check(owner.isActive)
        val executable = member as Executable
        val target =
            targets.getOrPut(executable) {
                check(targets.size < 128)
                Target(executable)
            }
        val observer = Observer(action)
        if (target.native == null) {
            target.native =
                owner.successfulObservation(executable) { call ->
                    if (owner.isActive) {
                        val parameter = ImmersiveCall(call, call.result())
                        target.observers.forEach {
                            if (it.active)
                                runCatching { it.callback(parameter) }.onFailure(owner::report)
                        }
                    }
                }
        }
        target.observers = target.observers + observer
        return AutoCloseable { release(target, null, observer) }
    }

    @Synchronized
    private fun release(target: Target, modifier: Modifier?, observer: Observer?) {
        modifier?.let {
            it.active = false
            target.modifiers = target.modifiers - it
        }
        observer?.let {
            it.active = false
            target.observers = target.observers - it
        }
        if (target.modifiers.isEmpty() && target.observers.isEmpty()) {
            target.native?.close()
            target.native = null
            targets.remove(target.member)
        }
    }
}

internal class ImmersiveResources : AutoCloseable {
    private val resources = ArrayList<() -> Unit>()
    private var closed = false

    fun register(action: () -> Unit) {
        val releaseNow = synchronized(resources) {
            if (closed) true
            else {
                check(resources.size < 128)
                resources.add(action)
                false
            }
        }
        if (releaseNow) {
            try {
                action()
            } catch (failure: Throwable) {
                synchronized(resources) { resources.add(action) }
                throw failure
            }
        }
    }

    override fun close() {
        val pending = synchronized(resources) {
            closed = true
            resources.toList().asReversed().also { resources.clear() }
        }
        var failure: Throwable? = null
        pending.forEach { action ->
            try {
                action()
            } catch (error: Throwable) {
                synchronized(resources) { resources.add(action) }
                failure = error
            }
        }
        failure?.let { throw it }
    }
}
