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

internal class ImmersiveHooks(private val owner: FeatureContext) {
    fun hook(member: Member, hook: ImmersiveHook): AutoCloseable =
        owner.exclusiveModification(member as Executable) { call ->
            if (
                member.declaringClass == android.view.View::class.java &&
                    member.name == "setVisibility"
            ) {
                val type = call.receiver()?.javaClass?.name
                if (
                    type !=
                        "com.tencent.mm.dynamicbackground.view.DynamicBackgroundGLSurfaceView" &&
                        type != "com.tencent.mm.plugin.story.ui.view.StoryMuteView"
                )
                    return@exclusiveModification call.proceed()
            }
            val param = ImmersiveCall(call)
            hook.beforeHookedMethod(param)
            param.arguments()
            if (param.shortCircuited) param.result
            else {
                var failure: Throwable? = null
                try {
                    param.hostResult(call.proceed())
                } catch (error: Throwable) {
                    failure = error
                }
                try {
                    hook.afterHookedMethod(param)
                } catch (error: Throwable) {
                    owner.report(error)
                }
                failure?.let { throw it }
                param.result
            }
        }

    fun after(member: Member, action: (ImmersiveCall) -> Unit): AutoCloseable {
        owner.after(member as Executable) { call -> action(ImmersiveCall(call, call.result())) }
        return AutoCloseable {}
    }
}

internal class ImmersiveResources : AutoCloseable {
    private val resources = ArrayList<() -> Unit>()

    fun register(action: () -> Unit) {
        check(resources.size < 128)
        resources.add(action)
    }

    override fun close() {
        var failure: Throwable? = null
        resources.toList().asReversed().forEach { action ->
            try {
                action()
                resources.remove(action)
            } catch (error: Throwable) {
                failure = error
            }
        }
        failure?.let { throw it }
    }
}
