package com.nice.mm.runtime.host.sidepanel

import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Fine vector discharge: a quiet orbit, tapered bolts, tiny branches and luminous endpoints. */
internal class AvatarHeaderEffect(private val host: View, private val content: View? = null) :
    Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bolt = Path()
    private val halo = RectF()
    private val density = host.resources.displayMetrics.density
    private val frame = Runnable {
        if (running && host.isShown && host.hasWindowFocus()) invalidateSelf()
    }
    private var running = false
    private var lightning = false
    private var width = 1.4f
    private var duration = 2400
    private var inset = 4f
    private var colors = intArrayOf(Color.CYAN, Color.BLUE, Color.MAGENTA)
    private var palette = ""

    fun update(
        value: String,
        speed: Int,
        stroke: Float,
        discharge: Boolean,
        scaleLightningWidth: Boolean = false,
        avatarInsetDp: Float = 4f,
    ) {
        if (palette != value) {
            palette = value
            colors = PanelPalette.parts(value).map(Color::parseColor).toIntArray()
        }
        duration = speed.coerceIn(800, 8000)
        width = stroke.coerceIn(.5f, 6f) * if (scaleLightningWidth) .85f else 1f
        lightning = discharge
        inset = avatarInsetDp
        if (!running) {
            running = true
            invalidateSelf()
        }
    }

    fun stop() {
        running = false
        host.removeCallbacks(frame)
    }

    override fun draw(canvas: Canvas) {
        if (!running || !host.isShown || !host.hasWindowFocus()) {
            host.removeCallbacks(frame)
            return
        }
        val target = content?.takeIf { it.parent === host }
        val cx =
            if (target != null && target.width > 0) target.left + target.width / 2f
            else bounds.exactCenterX()
        val cy =
            if (target != null && target.height > 0) target.top + target.height / 2f
            else bounds.exactCenterY()
        val rx =
            ((target?.width?.takeIf { it > 0 } ?: (bounds.width() - density * 18).toInt()) / 2f +
                    inset * density)
                .coerceAtLeast(4f)
        val ry =
            ((target?.height?.takeIf { it > 0 } ?: (bounds.height() - density * 18).toInt()) / 2f +
                    inset * density)
                .coerceAtLeast(4f)
        halo.set(cx - rx, cy - ry, cx + rx, cy + ry)
        val phase = (android.os.SystemClock.uptimeMillis() % duration) / duration.toFloat()
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        repeat(3) { index ->
            val angle = phase * 360f + index * 120f
            paint.color = colors[index]
            paint.alpha = 35
            paint.strokeWidth = density * width * 4
            canvas.drawArc(halo, angle, 42f, false, paint)
            paint.alpha = 215
            paint.strokeWidth = density * width * .65f
            canvas.drawArc(halo, angle, 42f, false, paint)
            if (lightning) {
                bolt.rewind()
                var endX = 0f
                var endY = 0f
                repeat(15) { node ->
                    val a = (angle + node * 4.8f) * PI.toFloat() / 180f
                    val envelope = sin(node / 14f * PI).toFloat()
                    val jitter = sin(node * 2.31f + phase * 28f + index) * density * 2.4f * envelope
                    val x = cx + cos(a) * (rx + jitter)
                    val y = cy + sin(a) * (ry + jitter)
                    if (node == 0) bolt.moveTo(x, y) else bolt.lineTo(x, y)
                    if (node == 7 || node == 11) {
                        val outward = density * (3f + envelope * 2)
                        bolt.lineTo(x + cos(a + .25f) * outward, y + sin(a + .25f) * outward)
                        bolt.moveTo(x, y)
                    }
                    endX = x
                    endY = y
                }
                paint.alpha = 42
                paint.strokeWidth = density * width * 3.8f
                canvas.drawPath(bolt, paint)
                paint.alpha = 230
                paint.strokeWidth = density * width * .65f
                canvas.drawPath(bolt, paint)
                paint.color = Color.WHITE
                paint.alpha = 210
                paint.strokeWidth = density * width * .24f
                canvas.drawPath(bolt, paint)
                paint.style = Paint.Style.FILL
                paint.alpha = 35
                canvas.drawCircle(endX, endY, density * 3.5f, paint)
                paint.alpha = 220
                canvas.drawCircle(endX, endY, density * .9f, paint)
                paint.style = Paint.Style.STROKE
            }
        }
        host.removeCallbacks(frame)
        host.postDelayed(frame, 33L)
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Drawable opacity is not used") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
