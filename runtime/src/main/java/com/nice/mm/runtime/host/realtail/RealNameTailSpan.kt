package com.nice.mm.runtime.host.realtail

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.text.style.ReplacementSpan
import com.nice.mm.core.membertitle.MemberTitleModel.ColorSpec

/** Source suffix paint semantics. Null color follows the native nickname; no View is retained. */
internal class RealNameTailSpan(private val color: ColorSpec?, private val weight: Int) : ReplacementSpan() {
    private var gradient: LinearGradient? = null
    private var left = Float.NaN
    private var right = Float.NaN

    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        val oldTypeface = paint.typeface
        val oldBold = paint.isFakeBoldText
        return try { applyWeight(paint); paint.measureText(text, start, end).toInt() }
        finally { paint.typeface = oldTypeface; paint.isFakeBoldText = oldBold }
    }
    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float,
                      top: Int, y: Int, bottom: Int, paint: Paint) {
        val oldColor = paint.color
        val oldShader = paint.shader
        val oldTypeface = paint.typeface
        val oldBold = paint.isFakeBoldText
        try {
            applyWeight(paint)
            color?.let { spec ->
                if (spec.isGradient) {
                    val edge = x + paint.measureText(text, start, end).coerceAtLeast(1f)
                    if (gradient == null || x != left || edge != right) {
                        gradient = LinearGradient(x, 0f, edge, 0f, spec.startColor(), spec.endColor(), Shader.TileMode.CLAMP)
                        left = x; right = edge
                    }
                    paint.shader = gradient
                } else { paint.shader = null; paint.color = spec.startColor() }
            }
            canvas.drawText(text, start, end, x, y.toFloat(), paint)
        } finally {
            paint.color = oldColor; paint.shader = oldShader
            paint.typeface = oldTypeface; paint.isFakeBoldText = oldBold
        }
    }
    private fun applyWeight(paint: Paint) {
        val current = paint.typeface
        if (Build.VERSION.SDK_INT >= 28) {
            paint.typeface = Typeface.create(current, weight.coerceIn(100, 900), current?.isItalic == true)
            paint.isFakeBoldText = false
        } else {
            paint.typeface = Typeface.create(current, if (weight >= 600) Typeface.BOLD else Typeface.NORMAL)
            paint.isFakeBoldText = weight >= 600
        }
    }
}
