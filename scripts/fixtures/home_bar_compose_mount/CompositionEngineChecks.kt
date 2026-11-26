package com.nice.mm.host.homebar

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

private class MainQueue : CoroutineDispatcher() {
    private val queued = ArrayDeque<Runnable>()
    override fun dispatch(context: CoroutineContext, block: Runnable) { queued.addLast(block) }
    fun drain() {
        var count = 0
        while (queued.isNotEmpty()) {
            check(++count <= 1000) { "Unbounded UI work" }
            queued.removeFirst().run()
        }
    }
}

fun main() {
    val main = MainQueue()
    val hostFrames = BroadcastFrameClock()
    val uiContext = main + hostFrames + object : MotionDurationScale { override val scaleFactor = 1f }
    var notifications = 0
    val errors = mutableListOf<Throwable>()
    val engine = HomeBarCompositionEngine(uiContext, errors::add) { notifications++ }
    engine.start()
    val legacyOwner = Job()
    try { ParentContextChecks.check(uiContext + legacyOwner, engine.recomposer) }
    finally { legacyOwner.cancel() }
    main.drain()

    var ticks = 0
    val effects = CoroutineScope(engine.recomposer.effectCoroutineContext)
    effects.launch { repeat(4) { withFrameNanos { ticks++ } } }
    main.drain()
    check(!hostFrames.hasAwaiters && ticks == 0) { "Created renderer requested a frame" }
    engine.started(true)
    main.drain()
    check(hostFrames.hasAwaiters)
    hostFrames.sendFrame(1_000_000L)
    main.drain()
    check(ticks == 1)
    engine.started(false)
    main.drain()
    hostFrames.sendFrame(2_000_000L)
    main.drain()
    check(ticks == 1 && !hostFrames.hasAwaiters) { "Stopped renderer delivered animation frames" }
    check(!engine.cleanupComplete()) { "Stopping destroyed the composition engine" }
    engine.started(true)
    main.drain()
    hostFrames.sendFrame(3_000_000L)
    main.drain()
    check(ticks == 2) { "Started renderer failed to resume" }
    println("PASS real Recomposer/pausable frame clock: CREATED/STOPPED pause frames, STARTED resumes; engine remains alive")

    val release = CompletableDeferred<Unit>()
    var finallyEntered = false
    effects.launch {
        try { awaitCancellation() }
        finally {
            finallyEntered = true
            withContext(NonCancellable) { release.await() }
        }
    }
    main.drain()
    engine.close()
    main.drain()
    check(finallyEntered && !engine.cleanupComplete() && notifications == 0) {
        "Cancellation was incorrectly reported as actual termination"
    }
    engine.close()
    main.drain()
    check(!engine.cleanupComplete() && notifications == 0)
    release.complete(Unit)
    main.drain()
    check(engine.cleanupComplete() && notifications == 1 && errors.isEmpty())
    engine.close()
    main.drain()
    check(notifications == 1 && !hostFrames.hasAwaiters)
    println("PASS real non-cooperative Recomposer effect child retains root until finally exits; repeated close is safe, one actual completion notification")

    repeat(20) {
        var doneA = 0
        var doneB = 0
        val a = HomeBarCompositionEngine(uiContext, errors::add) { doneA++ }
        val b = HomeBarCompositionEngine(uiContext, errors::add) { doneB++ }
        a.start(); b.start()
        a.started(true); b.started(true)
        main.drain()
        a.close(); main.drain()
        check(a.cleanupComplete() && !b.cleanupComplete() && doneA == 1 && doneB == 0)
        b.started(false); b.started(true); main.drain()
        b.close(); main.drain()
        check(b.cleanupComplete() && doneB == 1 && errors.isEmpty())
    }
    println("PASS 20 real two-session engine generations: independent close, lifecycle changes, no pending frame callbacks or reported failures")

    var rendererDone = 0
    val rendererEngine = HomeBarCompositionEngine(uiContext, errors::add) { rendererDone++ }
    rendererEngine.start()
    val rendererRelease = CompletableDeferred<Unit>()
    CoroutineScope(rendererEngine.recomposer.effectCoroutineContext).launch {
        try { awaitCancellation() }
        finally { withContext(NonCancellable) { rendererRelease.await() } }
    }
    main.drain()
    val renderer = RendererCleanupChecks.create(rendererEngine)
    renderer.closeWithParentFailure()
    main.drain()
    renderer.pending()
    main.drain()
    check(rendererDone == 0 && !rendererEngine.cleanupComplete())
    rendererRelease.complete(Unit)
    main.drain()
    check(rendererDone == 1 && rendererEngine.cleanupComplete())
    renderer.complete()
    check(errors.isEmpty())
    println("PASS freshly compiled production ComposeHomeBar.close disposes the real Composition once, destroys Lifecycle, clears ViewModelStore, retries parent removal, retains RenderResources while engine is pending, and releases after actual effect termination")
}
