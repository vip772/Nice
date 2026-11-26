package com.nice.mm.host.homebar

import android.os.Build
import androidx.annotation.DoNotInline
import androidx.annotation.RequiresApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.drawBackdrop as drawMiuixBackdrop
import top.yukonga.miuix.kmp.blur.highlight.Highlight

/**
 * Keeps miuix-blur 0.9.4-rc01's unsupported-platform behavior without loading its shader entry point.
 * The library's disabled draw node only draws its content and places it at the measured origin;
 * its optional outer graphics layer still applies. Surface/highlight/effect callbacks do not run.
 */
internal fun Modifier.drawHomeBarBackdrop(
    backdrop: Backdrop,
    shape: () -> Shape,
    effects: BackdropEffectScope.() -> Unit,
    highlight: (BackdropEffectScope.() -> Highlight?)? = null,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    onDrawBehind: (DrawScope.() -> Unit)? = null,
    onDrawBackdrop: DrawScope.(DrawScope.() -> Unit) -> Unit = { it() },
    onDrawSurface: (DrawScope.() -> Unit)? = null,
    onDrawFront: (DrawScope.() -> Unit)? = null,
    contentBlendMode: BlendMode = BlendMode.SrcOver,
    progressiveGradient: ProgressiveBlur? = null,
    enabled: Boolean = true,
): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return if (layerBlock != null) graphicsLayer(layerBlock) else this
    }
    return HomeBarBackdropApi33.draw(
        this, backdrop, shape, effects, highlight, layerBlock, onDrawBehind, onDrawBackdrop,
        onDrawSurface, onDrawFront, contentBlendMode, progressiveGradient, enabled,
    )
}

/** Keeps platform-effect initialization behind an optimizer-preserved API boundary. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object HomeBarBackdropApi33 {
    @DoNotInline
    fun draw(
        modifier: Modifier,
        backdrop: Backdrop,
        shape: () -> Shape,
        effects: BackdropEffectScope.() -> Unit,
        highlight: (BackdropEffectScope.() -> Highlight?)?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        onDrawBehind: (DrawScope.() -> Unit)?,
        onDrawBackdrop: DrawScope.(DrawScope.() -> Unit) -> Unit,
        onDrawSurface: (DrawScope.() -> Unit)?,
        onDrawFront: (DrawScope.() -> Unit)?,
        contentBlendMode: BlendMode,
        progressiveGradient: ProgressiveBlur?,
        enabled: Boolean,
    ): Modifier = modifier.drawMiuixBackdrop(
        backdrop = backdrop,
        shape = shape,
        effects = effects,
        highlight = highlight,
        layerBlock = layerBlock,
        onDrawBehind = onDrawBehind,
        onDrawBackdrop = onDrawBackdrop,
        onDrawSurface = onDrawSurface,
        onDrawFront = onDrawFront,
        contentBlendMode = contentBlendMode,
        progressiveGradient = progressiveGradient,
        enabled = enabled,
    )
}
