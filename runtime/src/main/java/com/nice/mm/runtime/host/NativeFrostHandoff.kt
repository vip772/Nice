package com.nice.mm.runtime.host

import android.os.Build
import android.os.Looper
import android.view.View
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import java.lang.reflect.Method
import java.util.WeakHashMap

/**
 * Shared ownership of WeChat's native frost flag. The field controls dispatchDraw,
 * while the getter keeps the host's logical request visible to layout read/write
 * cycles. Geometry and colors always remain native. Entries never retain views.
 * Each feature retains its own bounded claims until release actually succeeds.
 */
internal object NativeFrostHandoff {
    private const val MAX_VIEWS = 32
    private val states = WeakHashMap<View, State>()

    private class State(val getter: Method, val setter: Method, var requested: Boolean) {
        val owners = ArrayList<Any>(2)
        var nativeDepth = 0
    }

    private fun onMain() = Looper.myLooper() == Looper.getMainLooper()
    private fun requireMain() = check(onMain()) { "Native frost handoff requires main thread" }

    /** Both consumers use the same reviewed setter/getter interceptor and physical targets. */
    fun install(context: FeatureContext, getter: Method, setter: Method) {
        context.modify(getter) { call ->
            val actual = call.proceed()
            val state = if (onMain()) states[call.receiver() as? View] else null
            if (state != null && state.nativeDepth == 0) state.requested else actual
        }
        context.modify(setter, ::interceptRequest)
    }

    /** Also wraps a(ZIF): setter reentry must not record our substituted false as a host request. */
    fun interceptRequest(call: FeatureInvocation): Any? {
        val state = if (onMain()) states[call.receiver() as? View] else null
        if (state == null || state.nativeDepth != 0) return call.proceed()
        val requested = call.argument(0) as Boolean
        state.nativeDepth++
        try {
            call.argument(0, false)
            val result = call.proceed()
            // A failed host operation never publishes a request that did not complete.
            // This includes setters that throw after their substituted field write.
            state.requested = requested && Build.VERSION.SDK_INT >= 31
            return result
        } finally {
            try { call.argument(0, requested) } finally { state.nativeDepth-- }
        }
    }

    fun claim(view: View, owner: Any, getter: Method, setter: Method) {
        requireMain()
        val state = states[view] ?: run {
            check(states.size < MAX_VIEWS) { "Native frost handoff capacity exceeded" }
            State(getter, setter, getter.invoke(view) as Boolean).also { states[view] = it }
        }
        if (state.owners.none { it === owner }) {
            check(state.owners.size < 2) { "Native frost owner capacity exceeded" }
            state.owners.add(owner)
        }
        // Register ownership before invoking a setter that may throw after mutation.
        native(state) {
            if (state.getter.invoke(view) == true) state.setter.invoke(view, false)
        }
    }

    fun release(view: View, owner: Any) {
        requireMain()
        val state = states[view] ?: return
        val index = state.owners.indexOfFirst { it === owner }
        if (index < 0) return
        if (state.owners.size == 1) {
            native(state) {
                // A genuine later native field write wins over our temporary false.
                if (state.getter.invoke(view) == false) state.setter.invoke(view, state.requested)
            }
        }
        // Failed restoration retains this claim and its parent's cleanup debt for retry.
        state.owners.removeAt(index)
        if (state.owners.isEmpty()) states.remove(view)
    }

    private inline fun <T> native(state: State, action: () -> T): T {
        state.nativeDepth++
        try { return action() } finally { state.nativeDepth-- }
    }
}
