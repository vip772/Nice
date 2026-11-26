// InstallerX-Revived
// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2025-2026 InstallerX Revived contributors
//
// Portions of this file are derived from weishu/KernelSU
// (https://github.com/tiann/KernelSU)
// Copyright (C) KernelSU contributors
// Licensed under GPL-3.0
package com.nice.mm.host.homebar.animation

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.DoNotInline
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.util.fastCoerceIn
import com.nice.mm.host.homebar.inspectDragGestures
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.intellij.lang.annotations.Language

/** Common code never exposes the Android RuntimeShader implementation. */
internal interface InteractiveHighlight : AutoCloseable {
    val modifier: Modifier
    val gestureModifier: Modifier
    override fun close()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal object InteractiveHighlightApi33 {
    @DoNotInline
    fun create(
        animationScope: CoroutineScope,
        position: (size: Size, offset: Offset) -> Offset = { _, offset -> offset },
    ): InteractiveHighlight = ShaderInteractiveHighlight(animationScope, position)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class ShaderInteractiveHighlight(
    val animationScope: CoroutineScope,
    val position: (size: Size, offset: Offset) -> Offset,
) : InteractiveHighlight {

    private val pressProgressAnimationSpec =
        spring(0.5f, 300f, 0.001f)
    private val positionAnimationSpec =
        spring(0.5f, 300f, Offset.VisibilityThreshold)

    private val pressProgressAnimation =
        Animatable(0f, 0.001f)
    private val positionAnimation =
        Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)

    private var startPosition = Offset.Zero
    private var transitionJob: Job? = null
    private var positionJob: Job? = null
    val offset: Offset get() = positionAnimation.value - startPosition

    override fun close() {
        transitionJob?.cancel()
        positionJob?.cancel()
    }

    @Language("AGSL")
    private val shader =
        RuntimeShader(
            """
uniform float2 size;
layout(color) uniform half4 color;
uniform float radius;
uniform float2 position;

half4 main(float2 coord) {
    float dist = distance(coord, position);
    float intensity = smoothstep(radius, radius * 0.5, dist);
    return color * intensity;
}
"""
        )

    override val modifier: Modifier =
        Modifier.drawWithContent {
            val progress = pressProgressAnimation.value
            if (progress > 0f) {
                drawRect(
                    Color.White.copy(0.06f * progress),
                    blendMode = BlendMode.Plus
                )
                shader.apply {
                    val position = position(size, positionAnimation.value)
                    setFloatUniform("size", size.width, size.height)
                    setColorUniform("color", Color.White.copy(0.12f * progress).toArgb())
                    setFloatUniform("radius", size.minDimension * 1.2f)
                    setFloatUniform(
                        "position",
                        position.x.fastCoerceIn(0f, size.width),
                        position.y.fastCoerceIn(0f, size.height)
                    )
                }
                drawRect(
                    ShaderBrush(shader),
                    blendMode = BlendMode.Plus
                )
            }

            drawContent()
        }

    override val gestureModifier: Modifier =
        Modifier.pointerInput(this@ShaderInteractiveHighlight) {
            inspectDragGestures(
                onDragStart = { down ->
                    startPosition = down.position
                    transitionJob?.cancel()
                    transitionJob = animationScope.launch {
                        launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
                        launch { positionAnimation.snapTo(startPosition) }
                    }
                },
                onDragEnd = {
                    transitionJob?.cancel()
                    transitionJob = animationScope.launch {
                        launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
                        launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
                    }
                },
                onDragCancel = {
                    transitionJob?.cancel()
                    transitionJob = animationScope.launch {
                        launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
                        launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
                    }
                }
            ) { change, _ ->
                positionJob?.cancel()
                positionJob = animationScope.launch { positionAnimation.snapTo(change.position) }
            }
        }
}
