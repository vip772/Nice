package com.nice.mm.runtime.host.sidepanel

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Two bounded vector scenes. Hidden, unfocused and detached surfaces stop scheduling frames. */
internal class SidePanelEffects(context: Context, private val services: PanelServices) :
    View(context) {
    var running = false
        set(value) {
            if (field == value) return
            field = value
            removeCallbacks(frame)
            if (value) invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val frame = Runnable { if (running && isShown && hasWindowFocus()) invalidate() }
    private val density = resources.displayMetrics.density
    private var aurora: LinearGradient? = null

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        aurora =
            LinearGradient(
                0f,
                0f,
                w.toFloat(),
                h.toFloat(),
                intArrayOf(0x0063DCC8, 0x8063DCC8.toInt(), 0x7078A9FF, 0x60D5A6FF, 0x0063DCC8),
                null,
                Shader.TileMode.CLAMP,
            )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!services.isActive() || !running || !isShown || !hasWindowFocus()) return
        val time = android.os.SystemClock.uptimeMillis() / 1000f
        val orbit =
            services.preferences.getString(SidePanelAppearance.EFFECT_KIND, "aurora") == "orbit"
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        if (!orbit) {
            paint.shader = aurora
            repeat(3) { band ->
                path.rewind()
                repeat(33) { point ->
                    val x = width * point / 32f
                    val y =
                        height * (.18f + band * .25f) +
                            sin(point * .17f + time * .32f + band) * height * .07f
                    if (point == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                paint.strokeWidth = density * (18f - band * 4)
                paint.alpha = 28
                canvas.drawPath(path, paint)
                paint.strokeWidth = density * 1.1f
                paint.alpha = 130
                canvas.drawPath(path, paint)
            }
            paint.shader = null
        } else {
            paint.color = Color.rgb(120, 169, 255)
            repeat(3) { ring ->
                val cx = width * .5f
                val cy = height * (.24f + ring * .24f)
                val rx = width * (.36f + ring * .025f)
                val ry = height * .055f
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = density * .6f
                paint.alpha = 42
                canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, paint)
                repeat(3) { point ->
                    val angle = time * (.36f + ring * .08f) + point * PI.toFloat() * 2 / 3
                    val x = cx + cos(angle) * rx
                    val y = cy + sin(angle) * ry
                    paint.style = Paint.Style.FILL
                    paint.alpha = 30
                    canvas.drawCircle(x, y, density * 7, paint)
                    paint.alpha = 200
                    canvas.drawCircle(x, y, density * 1.7f, paint)
                }
            }
            val pulse = (time * .16f) % 1f
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = density * .8f
            paint.alpha = ((1 - pulse) * 36).toInt()
            canvas.drawCircle(width * .5f, height * .5f, width * pulse, paint)
        }
        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(190, 238, 255)
        repeat(12) { index ->
            val phase = (time * .09f + index * .137f) % 1f
            val x = width * ((index * .271f + .08f) % .94f)
            val y = height * (1f - phase)
            paint.alpha = (sin(phase * PI).coerceAtLeast(0.0) * 100).toInt()
            canvas.drawCircle(x, y, density * (if (index % 3 == 0) 1.4f else .7f), paint)
        }
        postDelayed(frame, 33L)
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        removeCallbacks(frame)
        if (hasWindowFocus && running) invalidate()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(frame)
        super.onDetachedFromWindow()
    }
}
