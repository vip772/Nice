// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2025-2026 InstallerX Revived contributors
//
// Portions of this file are derived from weishu/KernelSU
// (https://github.com/tiann/KernelSU)
// Copyright (C) KernelSU contributors
// Licensed under GPL-3.0
package com.nice.mm.host.homebar.animation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatorMutex
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.IntSize
import com.nice.mm.host.homebar.inspectDragGestures
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

class DampedDragAnimation(
    private val animationScope: CoroutineScope,
    val initialValue: Float,
    val valueRange: ClosedRange<Float>,
    val visibilityThreshold: Float,
    val initialScale: Float,
    val pressedScale: Float,
    val canDrag: (Offset) -> Boolean = { true },
    val onDragStarted: DampedDragAnimation.(position: Offset) -> Unit,
    val onDragStopped: DampedDragAnimation.() -> Unit,
    val onDragCancelled: DampedDragAnimation.() -> Unit = onDragStopped,
    val onDrag: DampedDragAnimation.(size: IntSize, dragAmount: Offset) -> Unit,
    val onTap: DampedDragAnimation.() -> Unit = {},
    val onLongPress: DampedDragAnimation.() -> Boolean = { false },
) {

    private val valueAnimationSpec =
        spring(1f, 1000f, visibilityThreshold)
    private val velocityAnimationSpec =
        spring(0.5f, 300f, visibilityThreshold * 10f)
    private val pressProgressAnimationSpec =
        spring(1f, 1000f, 0.001f)
    private val scaleXAnimationSpec =
        spring(0.6f, 250f, 0.001f)
    private val scaleYAnimationSpec =
        spring(0.7f, 250f, 0.001f)

    private val valueAnimation =
        Animatable(initialValue, visibilityThreshold)
    private val velocityAnimation =
        Animatable(0f, 5f)
    private val pressProgressAnimation =
        Animatable(0f, 0.001f)
    private val scaleXAnimation =
        Animatable(initialScale, 0.001f)
    private val scaleYAnimation =
        Animatable(initialScale, 0.001f)

    private val mutatorMutex = MutatorMutex()

    private val velocityTracker = VelocityTracker()
    private var requestedValue by mutableFloatStateOf(initialValue)
    private var dragging = false
    private var closed = false
    private val dragUpdates = DragTargetUpdates(
        animationScope,
        nextFrame = { withFrameNanos {} },
        apply = { target ->
            valueAnimation.snapTo(target)
            updateVelocity()
        },
    )
    // Composition disposal owns all animation jobs and the bounded gesture consumer.
    private var pressJob: Job? = null
    private var releaseJob: Job? = null
    private var programmaticJob: Job? = null
    private var longPressJob: Job? = null

    val value: Float get() = valueAnimation.value
    val targetValue: Float get() = requestedValue
    val pressProgress: Float get() = pressProgressAnimation.value
    val scaleX: Float get() = scaleXAnimation.value
    val scaleY: Float get() = scaleYAnimation.value
    val velocity: Float get() = velocityAnimation.value

    val modifier: Modifier = Modifier.pointerInput(this@DampedDragAnimation) {
        val touchSlopSquared = viewConfiguration.touchSlop.let { it * it }
        val longPressTimeoutMillis = viewConfiguration.longPressTimeoutMillis
        var downPosition = Offset.Zero
        var movedBeyondTouchSlop = false
        var longPressTriggered = false
        var longPressConsumed = false

        try {
            inspectDragGestures(
                onDragStart = { down ->
                    downPosition = down.position
                    movedBeyondTouchSlop = false
                    longPressTriggered = false
                    longPressConsumed = false
                    beginDrag()
                    press()
                    onDragStarted(down.position)
                    longPressJob = animationScope.launch {
                        delay(longPressTimeoutMillis)
                        longPressTriggered = true
                        if (onLongPress()) {
                            longPressConsumed = true
                            onDragCancelled()
                            release()
                        }
                    }
                },
                onDragEnd = {
                    longPressJob?.cancel()
                    longPressJob = null
                    if (!longPressConsumed) {
                        onDragStopped()
                        release()
                        if (!longPressTriggered && !movedBeyondTouchSlop) {
                            onTap()
                        }
                    }
                },
                onDragCancel = {
                    longPressJob?.cancel()
                    longPressJob = null
                    if (!longPressConsumed) {
                        onDragCancelled()
                        release()
                    }
                }
            ) { change, dragAmount ->
                if (longPressConsumed) return@inspectDragGestures

                val position = change.position
                val previousPosition = change.previousPosition

                if (!movedBeyondTouchSlop) {
                    val displacement = position - downPosition
                    movedBeyondTouchSlop = displacement.x * displacement.x +
                        displacement.y * displacement.y > touchSlopSquared
                    if (movedBeyondTouchSlop) {
                        longPressJob?.cancel()
                        longPressJob = null
                    }
                }

                val isInside = canDrag(position)
                val wasInside = canDrag(previousPosition)

                if (isInside && wasInside) {
                    onDrag(size, dragAmount)
                }
            }
        } finally {
            longPressJob?.cancel()
            longPressJob = null
            if (dragging && !closed) {
                onDragCancelled()
                release()
            }
        }
    }

    fun close() {
        closed = true
        dragging = false
        dragUpdates.close()
        longPressJob?.cancel()
        longPressJob = null
        pressJob?.cancel()
        releaseJob?.cancel()
        programmaticJob?.cancel()
    }

    fun press() {
        releaseJob?.cancel()
        if (closed) return
        pressJob?.cancel()
        pressJob = animationScope.launch {
            launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(pressedScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(pressedScale, scaleYAnimationSpec) }
        }
    }

    fun release() {
        if (closed) return
        releaseJob?.cancel()
        releaseJob = animationScope.launch {
            withFrameNanos {}
            if (value != targetValue) {
                val threshold = maxOf(visibilityThreshold, (valueRange.endInclusive - valueRange.start) * 0.025f)
                snapshotFlow { valueAnimation.value }
                    .filter { abs(it - targetValue) <= threshold }
                    .first()
            }
            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(initialScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(initialScale, scaleYAnimationSpec) }
        }
    }

    private fun beginDrag() {
        if (closed) return
        programmaticJob?.cancel()
        releaseJob?.cancel()
        dragging = true
        velocityTracker.resetTracking()
        dragUpdates.start()
    }

    fun updateValue(value: Float) {
        if (!dragging || closed) return
        requestedValue = value.coerceIn(valueRange)
        dragUpdates.offer(requestedValue)
    }

    fun finishDrag(value: Float) {
        animateToValue(value)
    }

    fun animateToValue(value: Float) {
        if (closed) return
        dragging = false
        dragUpdates.stop()
        requestedValue = value.coerceIn(valueRange)
        programmaticJob?.cancel()
        programmaticJob = animationScope.launch {
            mutatorMutex.mutate {
                press()
                val targetValue = requestedValue
                launch { valueAnimation.animateTo(targetValue, valueAnimationSpec) }
                if (velocity != 0f) {
                    launch { velocityAnimation.animateTo(0f, velocityAnimationSpec) }
                }
                release()
            }
        }
    }

    private suspend fun updateVelocity() {
        velocityTracker.addPosition(
            System.nanoTime() / 1_000_000L,
            Offset(value, 0f)
        )
        val range = valueRange.endInclusive - valueRange.start
        val targetVelocity = if (range > 0f) velocityTracker.calculateVelocity().x / range else 0f
        velocityAnimation.snapTo(targetVelocity)
    }
}
