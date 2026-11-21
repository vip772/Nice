package com.nice.mm.runtime.host.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.widget.TextView
import com.nice.mm.core.feature.HomeExtensionSettings as Settings
import com.nice.mm.core.feature.MonetPalette.Role
import com.nice.mm.runtime.host.monet.MonetUiTheme

/** Apply settings on draw so an already-open window follows the settings editor. */
internal class FloatingMusicLyricView(c: Context) : TextView(c) {
    private val settings = HomeExtensionSettings.preferences(c)
    private val defaultSpec = Settings.MUSIC_LYRIC_COLOR.defaultValue()
    private var colorSpec: String? = null
    private var shaderLeft = Float.NaN
    private var shaderRight = Float.NaN
    private var lyricShader: Shader? = null
    private var panelColor = 0
    private val panel = GradientDrawable().apply { cornerRadius = 18 * resources.displayMetrics.density }
    init { setTextColor(Color.WHITE); background = panel }

    override fun draw(canvas: Canvas) {
        val theme = MonetUiTheme.current(context)
        val spec = settings.getString(HomeExtensionSettings.LYRIC_COLOR, defaultSpec).orEmpty()
        val alpha = settings.getInt(HomeExtensionSettings.LYRIC_ALPHA, 40).coerceIn(0, 100) * 255 / 100
        val lyricTheme = theme.takeIf { spec == defaultSpec }
        val original = Color.BLACK
        // Keep contrast behind explicit lyric colors and on a partially transparent window.
        val surface = if (lyricTheme != null && (alpha == 255 || lyricTheme.isDark))
            lyricTheme.color(Role.SURFACE, original) else original
        val nextPanel = (alpha shl 24) or (surface and 0x00ffffff)
        if (panelColor != nextPanel) {
            panel.setColor(nextPanel)
            panelColor = nextPanel
        }
        val desiredText = if (lyricTheme != null) MonetUiTheme.readable(
            lyricTheme.color(Role.ON_SURFACE, Color.WHITE), Color.WHITE, surface, original,
        ) else Color.WHITE
        if (currentTextColor != desiredText) setTextColor(desiredText)
        prepareShader(if (lyricTheme != null) null else spec)
        super.draw(canvas)
    }

    private fun prepareShader(spec: String?) {
        val textLayout = layout
        if (spec == null || textLayout == null || textLayout.lineCount == 0) {
            lyricShader = null
            colorSpec = null
            return
        }
        // Match TextView layout coordinates, including padding and marquee.
        val left = minOf(textLayout.getLineLeft(0), textLayout.getLineRight(0))
        val right = maxOf(textLayout.getLineLeft(0), textLayout.getLineRight(0)).coerceAtLeast(left + 1f)
        if (spec != colorSpec || left != shaderLeft || right != shaderRight) {
            val colors = HomePalette.parts(spec).map { Color.parseColor(it) }.toIntArray()
            lyricShader = LinearGradient(left, 0f, right, 0f, colors, floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
            colorSpec = spec
            shaderLeft = left
            shaderRight = right
        }
    }

    override fun onDraw(canvas: Canvas) {
        // Text/layout updates share this TextPaint, so restore the shader right before drawing.
        paint.shader = lyricShader
        super.onDraw(canvas)
        postInvalidateDelayed(250)
    }
}
