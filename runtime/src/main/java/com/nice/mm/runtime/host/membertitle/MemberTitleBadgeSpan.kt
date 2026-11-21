package com.nice.mm.runtime.host.membertitle

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.text.style.ReplacementSpan
import com.nice.mm.core.membertitle.MemberTitleModel.ColorSpec

/** Original badge geometry and independent foreground/background gradients; Paint never escapes dirty. */
internal class MemberTitleBadgeSpan(
    private val background: ColorSpec,
    private val foreground: ColorSpec,
) : ReplacementSpan() {
    private val rect = RectF()
    private val backgroundGradient = Gradient()
    private val foregroundGradient = Gradient()

    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        val padding = (paint.textSize * .14f + .5f).toInt()
        val metrics = paint.fontMetricsInt
        fm?.apply {
            ascent = metrics.ascent - padding
            descent = metrics.descent + padding
            top = metrics.top - padding
            bottom = metrics.bottom + padding
        }
        return (paint.measureText(text, start, end) + horizontalPadding(paint) * 2).toInt()
    }

    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float,
                      top: Int, y: Int, bottom: Int, paint: Paint) {
        val oldColor = paint.color
        val oldShader = paint.shader
        val oldBold = paint.isFakeBoldText
        try {
            val padding = horizontalPadding(paint)
            val width = paint.measureText(text, start, end) + padding * 2
            rect.set(x, top + paint.textSize * .05f, x + width, bottom - paint.textSize * .05f)
            paint.shader = backgroundGradient.get(rect.left, rect.right, background)
            paint.color = background.startColor()
            canvas.drawRoundRect(rect, paint.textSize * .28f, paint.textSize * .28f, paint)
            paint.shader = foregroundGradient.get(rect.left, rect.right, foreground)
            paint.color = foreground.startColor()
            paint.isFakeBoldText = true
            canvas.drawText(text, start, end, x + padding, y.toFloat(), paint)
        } finally {
            paint.color = oldColor
            paint.shader = oldShader
            paint.isFakeBoldText = oldBold
        }
    }

    private fun horizontalPadding(paint: Paint) = (paint.textSize * .45f + .5f).toInt().toFloat()

    private class Gradient {
        private var left = Float.NaN
        private var right = Float.NaN
        private var colors: ColorSpec? = null
        private var shader: LinearGradient? = null
        fun get(x: Float, end: Float, value: ColorSpec): Shader? {
            if (!value.isGradient) return null
            if (left != x || right != end || value != colors) {
                left = x
                right = end
                colors = value
                shader = LinearGradient(x, 0f, end.coerceAtLeast(x + 1f), 0f,
                    value.startColor(), value.endColor(), Shader.TileMode.CLAMP)
            }
            return shader
        }
    }
}
