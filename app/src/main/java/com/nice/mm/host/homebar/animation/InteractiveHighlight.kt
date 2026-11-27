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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.util.fastCoerceIn
import org.intellij.lang.annotations.Language

/** Common code never exposes the Android RuntimeShader implementation. */
internal interface InteractiveHighlight {
    val modifier: Modifier
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal object InteractiveHighlightApi33 {
    @DoNotInline
    fun create(pressProgress: () -> Float, position: (Size) -> Offset): InteractiveHighlight =
        ShaderInteractiveHighlight(pressProgress, position)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class ShaderInteractiveHighlight(
    private val pressProgress: () -> Float,
    private val position: (Size) -> Offset,
) : InteractiveHighlight {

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
            val progress = pressProgress()
            if (progress > 0f) {
                drawRect(
                    Color.White.copy(0.06f * progress),
                    blendMode = BlendMode.Plus
                )
                shader.apply {
                    val position = position(size)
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
}
