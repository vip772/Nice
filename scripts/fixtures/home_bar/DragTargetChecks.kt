package com.nice.mm.host.homebar.animation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking

/** Runs the production consumer with real coroutines and a manually advanced frame boundary. */
fun main() = runBlocking {
    val owner = SupervisorJob()
    val scope = CoroutineScope(owner + Dispatchers.Unconfined)
    val frames = Channel<Unit>(Channel.RENDEZVOUS)
    val applied = mutableListOf<Float>()
    var frameRequests = 0
    val updates = DragTargetUpdates(scope, {
        frameRequests++
        frames.receive()
    }, { applied += it })
    fun frame() { check(frames.trySend(Unit).isSuccess) { "No pending frame" } }
    check(owner.children.count() == 0)
    updates.offer(99f)
    check(frameRequests == 0 && applied.isEmpty())
    updates.start()
    check(owner.children.count() == 1)
    updates.offer(0f)
    repeat(10000) { updates.offer(it.toFloat()) }
    check(frameRequests == 1 && applied.isEmpty())
    check(owner.children.count() == 1) { "Pointer events must not create consumers" }
    frame()
    check(applied == listOf(9999f)) { "Newest pre-frame target must win" }
    updates.offer(2f)
    updates.offer(1f)
    frame()
    check(applied == listOf(9999f, 1f)) { "Reverse drag must reach the consumer" }
    val requestsAtIdle = frameRequests
    check(owner.children.count() == 1)
    updates.stop()
    check(owner.children.count() == 0)
    updates.offer(88f)
    check(frameRequests == requestsAtIdle)
    repeat(20) { generation ->
        updates.start()
        updates.offer(-1f)
        updates.stop() // A cancelled gesture must not leak its target into the next one.
        updates.start()
        updates.offer(generation.toFloat())
        frame()
        check(applied.last() == generation.toFloat())
        updates.stop()
        check(owner.children.count() == 0)
    }
    updates.start()
    updates.offer(77f)
    val beforeClose = applied.toList()
    updates.close()
    check(owner.children.count() == 0)
    updates.start()
    updates.offer(66f)
    check(owner.children.count() == 0 && applied == beforeClose)
    updates.close()
    val applyGate = Channel<Unit>(Channel.RENDEZVOUS)
    val suspendedResults = mutableListOf<Float>()
    val suspended = DragTargetUpdates(scope, {}, { value ->
        applyGate.receive()
        suspendedResults += value
    })
    suspended.start()
    suspended.offer(1f)
    suspended.stop()
    check(owner.children.count() == 0 && suspendedResults.isEmpty())
    check(applyGate.trySend(Unit).isFailure) { "Stopped apply must not remain subscribed" }
    suspended.start()
    suspended.offer(2f)
    check(applyGate.trySend(Unit).isSuccess)
    check(suspendedResults == listOf(2f))
    suspended.close()
    applyGate.close()
    owner.cancel()
    frames.close()
    println("PASS production DragTargetUpdates: 10,000-target conflation, reversal, frame pacing, idle, cancel/restart x20, close/no late apply, cancellation during suspended apply")
    println("Scope: real coroutine consumer with manual frames; not Android input, pixels or a device performance measurement")
}