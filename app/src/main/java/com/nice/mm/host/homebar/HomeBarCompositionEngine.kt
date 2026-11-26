package com.nice.mm.host.homebar

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.PausableMonotonicFrameClock
import androidx.compose.runtime.Recomposer
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext

/** One renderer's platform engine, independent of host window tags and temporary view detach. */
internal class HomeBarCompositionEngine(
    uiContext: CoroutineContext,
    onFailure: (Throwable) -> Unit,
    onTerminated: () -> Unit,
) : AutoCloseable {
    private val owner = Job()
    private val frameClock = PausableMonotonicFrameClock(requireNotNull(uiContext[MonotonicFrameClock]))
    private val context = uiContext + frameClock + owner + CoroutineExceptionHandler { _, failure ->
        onFailure(failure)
    }
    val recomposer: Recomposer
    private var runner: Job? = null
    private var closing = false

    init {
        try {
            frameClock.pause()
            recomposer = Recomposer(context)
            recomposer.pauseCompositionFrameClock()
            // Root completion includes the runner, Recomposer effects and their still-running children.
            // This notification may run on the last child's thread; the runtime coalesces its retry.
            owner.invokeOnCompletion { onTerminated() }
        } catch (failure: Throwable) {
            owner.cancel()
            throw failure
        }
    }

    fun start() {
        check(!closing && runner == null)
        runner = CoroutineScope(context).launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                recomposer.runRecomposeAndApplyChanges()
            } finally {
                // A failed runner must not leave its effects or session root alive.
                owner.cancel()
            }
        }
    }

    fun started(started: Boolean) {
        if (closing) return
        if (started) {
            frameClock.resume()
            recomposer.resumeCompositionFrameClock()
        } else {
            frameClock.pause()
            recomposer.pauseCompositionFrameClock()
        }
    }

    override fun close() {
        closing = true
        frameClock.pause()
        try {
            recomposer.cancel()
        } finally {
            owner.cancel()
        }
    }

    fun cleanupComplete(): Boolean = owner.isCompleted
}
