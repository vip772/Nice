package com.nice.mm.runtime.host.floating

import android.graphics.drawable.GradientDrawable
import android.view.View
import kotlin.math.roundToInt

/** The mutation ledger owns restoration and Monet handoff; this is only a style cache. */
internal class FloatingChatCardVisuals(private val mutations: FloatingMutationLedger) {
    private val applied = FloatingHeaderWeakState<View, GradientDrawable>(weakValues = true)
    private val styles = FloatingHeaderWeakState<View, Pair<Int, Int>>()

    fun applyDarkSurface(view: View, cornerRadiusDp: Int) {
        if (!view.context.isDarkMode) return
        val width = view.resources.displayMetrics.density.roundToInt().coerceAtLeast(1)
        val style = cornerRadiusDp to width
        var background = applied[view]
        if (styles[view] != style || background == null) {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = cornerRadiusDp * view.resources.displayMetrics.density
                setColor(0xFF242424.toInt())
                setStroke(width, 0x24FFFFFF)
            }
            applied[view] = background
            styles[view] = style
        }
        // Equal background writes still acquire this generation's handoff/ownership layer.
        val target = background
        mutations.background(view) { if (view.background !== target) view.background = target }
    }

    fun close() { applied.clear(); styles.clear() }
}
