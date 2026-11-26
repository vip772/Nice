// SPDX-License-Identifier: GPL-3.0-only
package com.nice.mm.host.homebar.animation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** One bounded, frame-paced consumer per active gesture; no work or wakeups while idle. */
internal class DragTargetUpdates(
    private val scope: CoroutineScope,
    private val nextFrame: suspend () -> Unit,
    private val apply: suspend (Float) -> Unit,
) : AutoCloseable {
    private var targets: Channel<Float>? = null
    private var consumer: Job? = null
    private var closed = false

    fun start() {
        stop()
        if (closed) return
        val pending = Channel<Float>(Channel.CONFLATED)
        targets = pending
        consumer = scope.launch {
            for (received in pending) {
                nextFrame()
                // Targets arriving before this frame replace the earlier target, never queue up.
                val latest = pending.tryReceive().getOrNull() ?: received
                apply(latest)
            }
        }
    }

    fun offer(value: Float) {
        targets?.trySend(value)
    }

    fun stop() {
        targets?.close()
        targets = null
        consumer?.cancel()
        consumer = null
    }

    override fun close() {
        closed = true
        stop()
    }
}
