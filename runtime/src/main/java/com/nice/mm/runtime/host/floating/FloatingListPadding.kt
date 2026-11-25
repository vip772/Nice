package com.nice.mm.runtime.host.floating

import android.os.Looper
import android.view.View
import java.util.WeakHashMap

/**
 * The floating card and immersive underlay reserve the same physical input area.
 * Keep the largest requested overlap instead of feeding one owner's padding back
 * into the other's native baseline. State has weak view keys and no view values.
 */
object FloatingListPadding {
    private const val MAX_LISTS = 32
    private const val MAX_OWNERS = 2
    private class State(var base: Int, var written: Int) {
        val requests = WeakHashMap<Any, Int>(MAX_OWNERS)
    }
    private val states = WeakHashMap<View, State>()

    @JvmStatic fun set(owner: Any, view: View, extra: Int): Int {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Chat padding requires main thread" }
        var state = states[view]
        if (state == null) {
            check(states.size < MAX_LISTS) { "Chat padding capacity exceeded" }
            state = State(view.paddingBottom, view.paddingBottom)
            states[view] = state
        }
        if (!state.requests.containsKey(owner)) {
            check(state.requests.size < MAX_OWNERS) { "Chat padding owner capacity exceeded" }
        }
        // A fresh native measurement/layout can replace our value. It is the new base.
        if (view.paddingBottom != state.written) state.base = view.paddingBottom
        state.requests[owner] = extra.coerceAtLeast(0)
        val target = Math.addExact(state.base, state.requests.values.maxOrNull() ?: 0)
        writePadding(view, state, target)
        return target
    }

    @JvmStatic fun release(owner: Any, view: View) {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Chat padding requires main thread" }
        val state = states[view] ?: return
        if (!state.requests.containsKey(owner)) return
        if (view.paddingBottom == state.written) {
            val remaining = state.requests.entries.filter { it.key != owner }.maxOfOrNull { it.value } ?: 0
            val target = Math.addExact(state.base, remaining)
            writePadding(view, state, target)
        } else state.base = view.paddingBottom
        // Retain the claim until the setter succeeds so a failed cleanup can retry.
        state.requests.remove(owner)
        if (state.requests.isEmpty()) states.remove(view)
    }

    private fun writePadding(view: View, state: State, target: Int) {
        if (view.paddingBottom != target) {
            try {
                view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, target)
            } catch (failure: Throwable) {
                // A setter may mutate before throwing. Keep that write attributable
                // to this owner so retry cannot fold our overlap into the native base.
                try {
                    if (view.paddingBottom == target) state.written = target
                } catch (readFailure: Throwable) {
                    if (readFailure !== failure) failure.addSuppressed(readFailure)
                }
                throw failure
            }
        }
        state.written = target
    }

    @JvmStatic fun release(owner: Any) {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Chat padding requires main thread" }
        // At most 32 lists, only when the owner closes; never a frame callback.
        var failure: Throwable? = null
        for (view in states.keys.toList()) {
            try { release(owner, view) } catch (error: Throwable) {
                if (failure == null) failure = error else failure.addSuppressed(error)
            }
        }
        failure?.let { throw it }
    }
}
