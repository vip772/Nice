package com.nice.mm.runtime.host.floating

import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import com.nice.mm.core.feature.MonetPalette.Role
import com.nice.mm.runtime.host.monet.MonetColorPolicy
import com.nice.mm.runtime.host.monet.MonetUiTheme
import kotlin.math.roundToInt

internal const val FLOATING_CHROME_LIGHT = 0xfff7f7f7.toInt()
internal const val FLOATING_CHROME_DARK = 0xff1e1e1e.toInt()
private const val LEGACY_HEADER_DARK = 0xff242424.toInt()

/** Default chat chrome has one surface role, independent of which native layer provided it. */
internal fun floatingChromeColor(original: Int, colors: MonetUiTheme.Colors?): Int {
    val neutral = when (original or 0xff000000.toInt()) {
        FLOATING_CHROME_LIGHT, -1 -> FLOATING_CHROME_LIGHT
        FLOATING_CHROME_DARK, LEGACY_HEADER_DARK -> FLOATING_CHROME_DARK
        else -> return colors?.nativeBackgroundColor(original) ?: original
    }
    val fallback = (original and 0xff000000.toInt()) or (neutral and 0x00ffffff)
    return colors?.color(Role.SURFACE, fallback) ?: fallback
}

/** One published fill per live chat layout. The footer has no dependency on header activation. */
internal object FloatingChromeFill {
    private data class Fill(val owner: Any, val color: Int)
    private val fills = FloatingHeaderWeakState<View, Fill>(limit = 32)

    fun publish(owner: Any, layout: View, color: Int?) {
        if (color == null || (color ushr 24) == 0) {
            remove(owner, layout)
            return
        }
        val current = fills[layout]
        if (current?.owner === owner && current.color == color) return
        fills[layout] = Fill(owner, color)
    }

    fun color(layout: View?): Int? = layout?.let { fills[it]?.color }

    fun remove(owner: Any, layout: View) {
        if (fills[layout]?.owner === owner) fills.remove(layout)
    }

    fun remove(owner: Any) {
        for (layout in fills.keys.toList()) remove(owner, layout)
    }
}

/** The mutation ledger owns restoration and Monet handoff; this is only a style cache. */
internal class FloatingChatCardVisuals(private val mutations: FloatingMutationLedger) {
    private val applied = FloatingHeaderWeakState<View, GradientDrawable>(weakValues = true)
    private data class Style(val radius: Int, val stroke: Int, val color: Int, val nativeSurfaceColor: Int? = null)
    private val styles = FloatingHeaderWeakState<View, Style>()

    fun applyIntegratedSurface(view: View, cornerRadiusDp: Int, transparent: Boolean = false) {
        if (transparent) {
            applySurface(view, cornerRadiusDp, android.graphics.Color.TRANSPARENT, false)
            return
        }
        val dark = view.context.isDarkMode
        val base = if (dark) FLOATING_CHROME_DARK else FLOATING_CHROME_LIGHT
        if (!dark) {
            val background = view.background
            if (background == null || background !== applied[view]) {
                if (background?.javaClass != ColorDrawable::class.java || background.colorFilter != null ||
                    view.backgroundTintList != null) return
                val native = (background as ColorDrawable).color
                if (native != FLOATING_CHROME_LIGHT && native != -1) return
            }
        }
        applySurface(view, cornerRadiusDp, floatingChromeColor(base, MonetUiTheme.current(view.context)), dark)
    }

    private fun nativeHeaderSurfaceColor(view: View): Int? {
        if (view.background === applied[view]) return styles[view]?.nativeSurfaceColor
        val background = com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.logicalBackground(view)
        if (background?.javaClass != ColorDrawable::class.java || background.colorFilter != null ||
            view.backgroundTintList != null) return null
        return (background as ColorDrawable).color
    }

    /**
     * The integrated chat title is module-owned chrome, unlike arbitrary message/widget cards.
     * Map only native ColorDrawable neutrals through the shared surface policy; retain the
     * source color while transparent immersive chrome is temporarily displayed.
     */
    fun applyIntegratedHeaderSurface(view: View, cornerRadiusDp: Int, transparent: Boolean = false) {
        if (transparent) {
            applySurface(view, cornerRadiusDp, android.graphics.Color.TRANSPARENT, false,
                nativeHeaderSurfaceColor(view))
            return
        }
        val nativeColor = nativeHeaderSurfaceColor(view)
        if (view.context.isDarkMode) {
            applySurface(view, cornerRadiusDp,
                floatingChromeColor(FLOATING_CHROME_DARK, MonetUiTheme.current(view.context)),
                true, nativeColor)
            return
        }
        if (nativeColor != null) {
            val role = MonetColorPolicy.role(nativeColor, MonetColorPolicy.Use.BACKGROUND,
                true, false, false, false)
            if (role == Role.SURFACE || role == Role.BACKGROUND || role == Role.SURFACE_VARIANT) {
                val colors = MonetUiTheme.current(view.context)
                val fallback = (nativeColor and 0xff000000.toInt()) or
                    (FLOATING_CHROME_LIGHT and 0x00ffffff)
                val color = colors?.takeIf { it.surfaces() }?.nativeBackgroundColor(nativeColor) ?: fallback
                applySurface(view, cornerRadiusDp, color, false, nativeColor)
                return
            }
        }
        applyIntegratedSurface(view, cornerRadiusDp)
    }

    /** Only verified announcement shells/content may normalize a solid native shape. */
    fun applyAnnouncementSurface(view: View, cornerRadiusDp: Int, transparent: Boolean,
                                 neutralOnly: Boolean = false) {
        val background = com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.logicalBackground(view)
        val nativeColor = if (background === applied[view]) styles[view]?.nativeSurfaceColor
            else if (view.backgroundTintList != null || background?.colorFilter != null) null
            else when (background?.javaClass) {
                ColorDrawable::class.java -> (background as ColorDrawable).color
                GradientDrawable::class.java -> (background as GradientDrawable).color?.defaultColor
                else -> null
            }
        val role = nativeColor?.let { MonetColorPolicy.role(it, MonetColorPolicy.Use.BACKGROUND,
            true, false, false, false) }
        val neutral = role == Role.SURFACE || role == Role.BACKGROUND || role == Role.SURFACE_VARIANT
        if (neutralOnly && !neutral) return
        if (transparent) {
            applySurface(view, cornerRadiusDp, android.graphics.Color.TRANSPARENT, false, nativeColor)
            return
        }
        if (!neutral || nativeColor == null) return
        val dark = view.context.isDarkMode
        val fallback = (nativeColor and 0xff000000.toInt()) or
            ((if (dark) FLOATING_CHROME_DARK else FLOATING_CHROME_LIGHT) and 0x00ffffff)
        val colors = MonetUiTheme.current(view.context)
        val color = colors?.takeIf { it.surfaces() }?.nativeBackgroundColor(nativeColor) ?: fallback
        applySurface(view, cornerRadiusDp, color, dark, nativeColor)
    }

    /** Native c/d replace hyi's background before g/j animate its outline. Stable frames do no write. */
    fun refreshAnnouncementSurface(view: View, cornerRadiusDp: Int, transparent: Boolean) {
        if (com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.logicalBackground(view) !== applied[view])
            applyAnnouncementSurface(view, cornerRadiusDp, transparent, neutralOnly = true)
    }

    /** xq's one-pixel neutral separator must not cover an explicitly transparent card. */
    fun applyAnnouncementDivider(view: View, transparent: Boolean) {
        if (!transparent) {
            mutations.release(view)
            return
        }
        val background = com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.logicalBackground(view)
        if (view.backgroundTintList != null || background?.javaClass != ColorDrawable::class.java ||
            background.colorFilter != null) return
        val role = MonetColorPolicy.role((background as ColorDrawable).color, MonetColorPolicy.Use.OUTLINE,
            true, false, false, false)
        if (role == Role.OUTLINE) mutations.setBackground(view, null)
    }

    fun displayedFill(view: View): Int? {
        if (view.backgroundTintList != null) return null
        val background = view.background ?: return null
        if (background.colorFilter != null) return null
        if (background === applied[view]) return styles[view]?.color
        return if (background.javaClass == ColorDrawable::class.java) (background as ColorDrawable).color else null
    }

    fun applyDarkSurface(view: View, cornerRadiusDp: Int) {
        if (view.context.isDarkMode) applySurface(view, cornerRadiusDp, LEGACY_HEADER_DARK, true)
    }

    private fun applySurface(view: View, cornerRadiusDp: Int, color: Int, stroke: Boolean,
                             nativeSurfaceColor: Int? = null) {
        val width = if (stroke) view.resources.displayMetrics.density.roundToInt().coerceAtLeast(1) else 0
        val style = Style(cornerRadiusDp, width, color, nativeSurfaceColor)
        var background = applied[view]
        if (styles[view] != style || background == null) {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = cornerRadiusDp * view.resources.displayMetrics.density
                setColor(color)
                if (width > 0) setStroke(width, 0x24FFFFFF)
            }
            applied[view] = background
            styles[view] = style
        }
        // Equal logical writes still acquire this generation's handoff/ownership layer.
        mutations.setBackground(view, background)
    }

    fun close() { applied.clear(); styles.clear() }
}
