package com.nice.mm.host.homebar

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import com.nice.mm.host.homebar.animation.DampedDragAnimation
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

    checkIndicatorMotion(main, hostFrames, uiContext, errors)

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

private fun checkIndicatorMotion(
    main: MainQueue,
    hostFrames: BroadcastFrameClock,
    uiContext: CoroutineContext,
    errors: MutableList<Throwable>,
) {
    var done = 0
    val engine = HomeBarCompositionEngine(uiContext, errors::add) { done++ }
    engine.start()
    engine.started(true)
    val animation = DampedDragAnimation(
        animationScope = CoroutineScope(engine.recomposer.effectCoroutineContext),
        initialValue = 0f,
        valueRange = 0f..3f,
        visibilityThreshold = 0.001f,
        initialScale = 1f,
        pressedScale = 1.39f,
        onDragStarted = {}, onDragStopped = {}, onDrag = { _, _ -> },
    )
    var frameTime = 10_000_000_000L
    fun frame() {
        main.drain()
        hostFrames.sendFrame(frameTime)
        frameTime += 16_666_667L
        main.drain()
    }
    val tabWidth = 285.5f // Verify pixel snapping for a non-integral tab width.
    fun offset(ltr: Boolean) = homeBarIndicatorOffset(animation.value, tabWidth, ltr)
    check(offset(true) == 0)
    animation.animateToValue(3f)
    repeat(4) { frame() }
    check(offset(true) in 1..856) { "A tap must move the pill before its final frame" }
    repeat(80) { frame() }
    check(animation.value == 3f && offset(true) == 857 && offset(false) == -857)
    animation.animateToValue(1f)
    repeat(80) { frame() }
    check(animation.value == 1f && offset(true) == 286 && offset(false) == -286)

    // Start the real animation's gesture path without faking Android pointer dispatch.
    val beginDrag = DampedDragAnimation::class.java.getDeclaredMethod("beginDrag").apply { isAccessible = true }
    beginDrag.invoke(animation)
    animation.press()
    repeat(500) { animation.updateValue(it / 200f) }
    check(animation.value == 1f) { "Pointer events must not move the layer outside a frame" }
    repeat(2) { frame() }
    check(animation.value == 499 / 200f && offset(true) == 712 && animation.pressProgress > 0f)
    animation.updateValue(0.75f)
    engine.started(false)
    repeat(3) { frame() }
    check(animation.value == 499 / 200f) { "Drag should not publish frames to a stopped window" }
    engine.started(true)
    repeat(2) { frame() }
    check(animation.value == 0.75f && offset(true) == 214 && offset(false) == -214)
    animation.finishDrag(1f) // Cancellation restores the committed index.
    repeat(80) { frame() }
    check(animation.value == 1f && animation.pressProgress == 0f)
    animation.close()
    engine.close()
    main.drain()
    check(done == 1 && !hostFrames.hasAwaiters && errors.isEmpty()) { "Motion failure or retained frame: $errors" }
    println("PASS production pill motion on real Recomposer: tap animation, LTR/RTL, conflated drag/reverse, STOP/START, cancel-to-selected, close")
}
