package com.nice.mm.runtime.host.groupbar

import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import java.lang.reflect.Executable

/** Source before/after phases translated to native API102; no legacy hook runtime. */
internal class GroupBarCall(private val call: FeatureInvocation, initial: Any? = null) {
    val thisObject: Any
        get() = requireNotNull(call.receiver())

    private var argumentSnapshot: Array<Any?>? = null
    fun argumentOrNull(index: Int): Any? {
        val snapshot = argumentSnapshot
        if (snapshot != null) return snapshot.getOrNull(index)
        return if (index in 0 until call.argumentCount()) call.argument(index) else null
    }

    val args: Array<Any?>
        get() =
            argumentSnapshot
                ?: Array(call.argumentCount()) { call.argument(it) }.also { argumentSnapshot = it }

    var result: Any? = initial
        set(value) {
            field = value
            replaced = true
        }

    var replaced = false
        private set

    fun hostResult(value: Any?) {
        result = value
        replaced = false
    }

    fun applyArguments() {
        argumentSnapshot?.forEachIndexed { index, value ->
            if (value !== call.argument(index)) call.argument(index, value)
        }
    }
}

internal open class GroupBarHook(val observation: Boolean = false) {
    open fun beforeHookedMethod(param: GroupBarCall) = Unit

    open fun afterHookedMethod(param: GroupBarCall) = Unit
}

/** One owned target even if ListView and RecyclerView inherit the same platform method. */
internal class GroupBarHooks(private val feature: FeatureContext) {
    private val installed = HashSet<Executable>()

    fun hook(method: Executable, action: GroupBarHook): AutoCloseable {
        if (!installed.add(method)) return AutoCloseable {}
        try {
            if (action.observation) {
                return feature.successfulObservation(method) { call ->
                    action.afterHookedMethod(GroupBarCall(call, call.result()))
                }
            }
            return feature.exclusiveModification(method) { call ->
                val param = GroupBarCall(call)
                action.beforeHookedMethod(param)
                param.applyArguments()
                var failure: Throwable? = null
                if (!param.replaced) {
                    try {
                        param.hostResult(call.proceed())
                    } catch (error: Throwable) {
                        failure = error
                    }
                }
                try {
                    action.afterHookedMethod(param)
                } catch (error: Throwable) {
                    feature.report(error)
                }
                failure?.let { throw it }
                param.result
            }
        } catch (failure: Throwable) {
            installed.remove(method)
            throw failure
        }
    }
}
