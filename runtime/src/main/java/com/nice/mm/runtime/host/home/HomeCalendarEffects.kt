package com.nice.mm.runtime.host.home

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.SweepGradient
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Cached geometry and shaders; only the small highlight paths change during a frame. */
internal class HomeCalendarEffects {
    private val outline = Path()
    private val trail = Path()
    private val measure = PathMeasure()
    private val rotation = Matrix()
    private val position = FloatArray(2)
    private var gradient: SweepGradient? = null
    private var width = -1f
    private var height = -1f
    private var perimeter = 0f

    fun draw(canvas: Canvas, ink: Paint, bounds: RectF, style: Int, phase: Float, density: Float) {
        if (width != bounds.width() || height != bounds.height()) {
            width = bounds.width(); height = bounds.height()
            outline.reset()
            outline.addRoundRect(bounds, minOf(width, height) / 2f, minOf(width, height) / 2f, Path.Direction.CW)
            measure.setPath(outline, true)
            perimeter = measure.length
            gradient = SweepGradient(bounds.centerX(), bounds.centerY(),
                intArrayOf(0xFF68F0DA.toInt(), 0xFF7DAAFF.toInt(), 0xFFF0A4F9.toInt(), 0xFF68F0DA.toInt()), null)
        }
        if (perimeter <= 0f) return
        ink.style = Paint.Style.STROKE
        ink.strokeCap = Paint.Cap.ROUND
        rotation.setRotate(phase * 360f, bounds.centerX(), bounds.centerY())
        gradient?.setLocalMatrix(rotation)
        ink.shader = gradient
        ink.strokeWidth = density * 1.4f
        ink.alpha = 100
        canvas.drawPath(outline, ink)
        when (style) {
            0 -> {
                segment(phase, .48f)
                ink.alpha = 38; ink.strokeWidth = density * 5f; canvas.drawPath(trail, ink)
                ink.alpha = 255; ink.strokeWidth = density * 1.7f; canvas.drawPath(trail, ink)
            }
            1 -> repeat(2) { index ->
                val head = (phase + index * .5f) % 1f
                segment(head, .19f)
                ink.alpha = 70; ink.strokeWidth = density * 4f; canvas.drawPath(trail, ink)
                ink.alpha = 255; ink.strokeWidth = density * 1.5f; canvas.drawPath(trail, ink)
                measure.getPosTan(((head + .19f) % 1f) * perimeter, position, null)
                ink.style = Paint.Style.FILL
                canvas.drawCircle(position[0], position[1], density * 2.1f, ink)
                ink.style = Paint.Style.STROKE
            }
            else -> {
                val pulse = ((sin(phase * 2 * PI) + 1) * .5).toFloat()
                ink.alpha = (100 + 130 * pulse).toInt(); ink.strokeWidth = density * (1.1f + pulse)
                canvas.drawPath(outline, ink)
                ink.shader = null; ink.color = Color.WHITE; ink.alpha = 230
                repeat(6) { index ->
                    val offset = (phase + index / 6f) % 1f
                    measure.getPosTan(offset * perimeter, position, null)
                    val radius = density * (1f + .8f * ((cos((phase + index / 6f) * 2 * PI) + 1) * .5).toFloat())
                    val x = position[0]; val y = position[1]
                    canvas.drawLine(x - radius * 1.6f, y, x + radius * 1.6f, y, ink)
                    canvas.drawLine(x, y - radius * 1.6f, x, y + radius * 1.6f, ink)
                }
            }
        }
        ink.shader = null; ink.alpha = 255
    }

    private fun segment(start: Float, fraction: Float) {
        trail.reset()
        val first = start * perimeter
        val last = first + fraction * perimeter
        measure.getSegment(first, minOf(last, perimeter), trail, true)
        if (last > perimeter) measure.getSegment(0f, last - perimeter, trail, true)
    }
}
