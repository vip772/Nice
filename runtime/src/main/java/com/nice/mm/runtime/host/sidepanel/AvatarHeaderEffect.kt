package com.nice.mm.runtime.host.sidepanel

import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A closed luminous ring with a continuous electric contour; no separated arc segments. */
internal class AvatarHeaderEffect(
    private val host: View,
    private val content: View? = null,
    private val active: () -> Boolean = { true },
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val contour = Path()
    private val ring = RectF()
    private val matrix = Matrix()
    private val density = host.resources.displayMetrics.density
    private val frame = Runnable { if (visible()) invalidateSelf() }
    private var running = false
    private var lightning = false
    private var stroke = 1.4f
    private var duration = 2400
    private var inset = 4f
    private var palette = ""
    private var colors = intArrayOf(Color.CYAN, Color.BLUE, Color.MAGENTA, Color.CYAN)
    private var gradient: SweepGradient? = null
    private var gradientX = Float.NaN
    private var gradientY = Float.NaN

    fun update(
        value: String,
        speed: Int,
        width: Float,
        discharge: Boolean,
        scaleLightningWidth: Boolean = false,
        avatarInsetDp: Float = 4f,
    ) {
        if (!active()) {
            stop()
            return
        }
        if (palette != value) {
            palette = value
            val selected = PanelPalette.parts(value).map(Color::parseColor)
            colors = intArrayOf(selected[0], selected[1], selected[2], selected[0])
            gradient = null
        }
        duration = speed.coerceIn(800, 8000)
        stroke = width.coerceIn(.5f, 6f) * if (scaleLightningWidth) .85f else 1f
        lightning = discharge
        inset = avatarInsetDp
        if (!running) {
            running = true
            invalidateSelf()
        }
    }

    private fun visible() = running && active() && host.isShown && host.hasWindowFocus()

    fun stop() {
        running = false
        host.removeCallbacks(frame)
    }

    override fun draw(canvas: Canvas) {
        if (!visible()) {
            host.removeCallbacks(frame)
            return
        }
        val target = content?.takeIf { it.parent === host && it.width > 0 && it.height > 0 }
        val cx = target?.let { it.left + it.width / 2f } ?: bounds.exactCenterX()
        val cy = target?.let { it.top + it.height / 2f } ?: bounds.exactCenterY()
        val padding = density * (stroke * 2f + 2f)
        val maxRx = (bounds.width() / 2f - padding).coerceAtLeast(2f)
        val maxRy = (bounds.height() / 2f - padding).coerceAtLeast(2f)
        val rx =
            ((target?.width?.div(2f) ?: (maxRx - inset * density)) + inset * density).coerceIn(
                2f,
                maxRx,
            )
        val ry =
            ((target?.height?.div(2f) ?: (maxRy - inset * density)) + inset * density).coerceIn(
                2f,
                maxRy,
            )
        ring.set(cx - rx, cy - ry, cx + rx, cy + ry)
        if (gradient == null || gradientX != cx || gradientY != cy) {
            gradient = SweepGradient(cx, cy, colors, null)
            gradientX = cx
            gradientY = cy
        }
        val phase = (android.os.SystemClock.uptimeMillis() % duration) / duration.toFloat()
        matrix.setRotate(phase * 360f, cx, cy)
        gradient!!.setLocalMatrix(matrix)
        paint.shader = gradient
        paint.style = Paint.Style.STROKE
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = density * stroke * 3.5f
        paint.alpha = 42
        canvas.drawOval(ring, paint)
        paint.strokeWidth = density * stroke
        paint.alpha = 220
        canvas.drawOval(ring, paint)
        if (lightning) {
            contour.rewind()
            repeat(97) { node ->
                val angle = node * PI.toFloat() * 2f / 96f
                val displacement =
                    (sin(angle * 19f - phase * PI.toFloat() * 8f) * .65f +
                        sin(angle * 31f + phase * PI.toFloat() * 12f) * .35f) * density * 1.6f
                val x = cx + cos(angle) * (rx + displacement)
                val y = cy + sin(angle) * (ry + displacement)
                if (node == 0) contour.moveTo(x, y) else contour.lineTo(x, y)
            }
            contour.close()
            paint.strokeWidth = density * stroke * 2.3f
            paint.alpha = 70
            canvas.drawPath(contour, paint)
            paint.strokeWidth = density * stroke * .55f
            paint.alpha = 245
            canvas.drawPath(contour, paint)
        }
        paint.shader = null
        host.removeCallbacks(frame)
        host.postDelayed(frame, 33L)
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Drawable opacity is not used") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
