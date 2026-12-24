package com.nice.mm.runtime.host.voice

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.SweepGradient
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import com.nice.mm.core.feature.MonetPalette.Role
import com.nice.mm.runtime.host.monet.MonetUiTheme
import kotlin.math.roundToInt
import kotlin.math.sin

/** A single child of the foreground WeChat decor. Touch coordinates are local except during a drag. */
internal class FloatingVoiceView(
    context: Context,
    private val placement: Placement,
    private val toggle: () -> Unit,
    private val seek: (Int) -> Unit,
) : View(context), ViewTreeObserver.OnGlobalLayoutListener {
    class Placement(var horizontal: Float = .94f, var vertical: Float = .65f)

    private val dp = resources.displayMetrics.density
    private val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private fun color(role: Role, light: Long, dark: Long) =
        MonetUiTheme.color(context, role, (if (night) dark else light).toInt())
    private val surface = color(Role.SURFACE, 0xfffcfaff, 0xff211f28)
    private val ink = color(Role.ON_SURFACE, 0xff24212e, 0xfff2edff)
    private val accent = color(Role.PRIMARY, 0xff6451b1, 0xffcbbcff)
    private val onAccent = color(Role.ON_PRIMARY, 0xffffffff, 0xff302060)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * dp }
    private val matrix = Matrix()
    private val shape = RectF()
    private val arrow = Path()
    private val visible = Rect()
    private val origin = IntArray(2)
    private var rootWidth = -1
    private var rootHeight = -1
    private var lastInsets: WindowInsets? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var leftLimit = 0f
    private var topLimit = 0f
    private var spanX = 0f
    private var spanY = 0f
    private var downX = 0f
    private var downY = 0f
    private var initialX = 0f
    private var initialY = 0f
    private var dragging = false
    private var seeking = false
    private var cancelled = false
    private var button = false
    private var preview = 0f
    private var position = 0
    private var duration = 0
    private var speed = 0f
    private var sampledAt = 0L
    private var lastSecond = -1
    private var time = ""
    private val trackStart get() = height + 2f * dp
    private val trackEnd get() = width - 18f * dp
    private val trackY get() = height * .36f
    private var capsule = false

    init {
        isClickable = true
        isFocusable = true
        elevation = 8 * dp
    }

    fun display(wide: Boolean, millis: Int, length: Int, rate: Float, sample: Long) {
        if (wide != capsule) {
            capsule = wide
            requestLayout()
        }
        position = millis.coerceIn(0, length)
        if (duration != length) lastSecond = -1
        duration = length
        speed = rate
        sampledAt = sample
        contentDescription = if (speed > 0) "暂停语音" else "播放语音"
        invalidate()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val h = minOf((52 * dp).roundToInt(), MeasureSpec.getSize(heightSpec))
        setMeasuredDimension(minOf(if (capsule) (198 * dp).roundToInt() else h, MeasureSpec.getSize(widthSpec)), h)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        rootWidth = -1
        val pad = 2 * dp
        shape.set(pad, pad, w - pad, h - pad)
        val center = h * .5f
        arrow.rewind()
        arrow.moveTo(center - 5 * dp, center - 9 * dp)
        arrow.lineTo(center + 9 * dp, center)
        arrow.lineTo(center - 5 * dp, center + 9 * dp)
        arrow.close()
        outline.shader = if (capsule) SweepGradient(w * .5f, center,
            intArrayOf(accent, 0xff18cbb5.toInt(), 0xff5993ff.toInt(), 0xffe650ae.toInt(), accent), null) else null
        onGlobalLayout()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnGlobalLayoutListener(this)
    }

    override fun onDetachedFromWindow() {
        cancelled = true
        seeking = false
        viewTreeObserver.removeOnGlobalLayoutListener(this)
        super.onDetachedFromWindow()
    }

    override fun onGlobalLayout() {
        val root = parent as? ViewGroup ?: return
        if (width <= 0 || height <= 0) return
        // Layout elsewhere in chat does not invalidate the usable area or the drag position.
        val insets = root.rootWindowInsets
        if (rootWidth == root.width && rootHeight == root.height && insets == lastInsets) return
        root.getWindowVisibleDisplayFrame(visible)
        root.getLocationOnScreen(origin)
        visible.offset(-origin[0], -origin[1])
        if (!visible.intersect(0, 0, root.width, root.height)) return
        rootWidth = root.width
        rootHeight = root.height
        lastInsets = insets
        leftLimit = visible.left.toFloat()
        topLimit = visible.top.toFloat()
        spanX = (visible.width() - width).coerceAtLeast(0).toFloat()
        spanY = (visible.height() - height).coerceAtLeast(0).toFloat()
        x = leftLimit + placement.horizontal * spanX
        y = topLimit + placement.vertical * spanY
    }

    private fun clock(ms: Int): String {
        val seconds = ms / 1000
        return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
    }

    override fun onDraw(canvas: Canvas) {
        val center = height * .5f
        val playing = speed > 0f
        paint.color = if (capsule) surface else accent
        canvas.drawRoundRect(shape, center, center, paint)
        paint.color = if (capsule) accent else onAccent
        if (playing) {
            paint.strokeWidth = 4 * dp
            canvas.drawLine(center - 4 * dp, center - 7 * dp, center - 4 * dp, center + 7 * dp, paint)
            canvas.drawLine(center + 4 * dp, center - 7 * dp, center + 4 * dp, center + 7 * dp, paint)
        } else canvas.drawPath(arrow, paint)
        if (!capsule) return

        val now = SystemClock.uptimeMillis()
        if (playing) {
            val phase = (now % 3200L) / 3200f
            matrix.setRotate(phase * 360f, width * .5f, center)
            outline.shader?.setLocalMatrix(matrix)
            outline.alpha = (192 + 63 * sin(phase * 4 * Math.PI)).roundToInt()
            if (isAttachedToWindow && isShown && windowVisibility == VISIBLE) postInvalidateOnAnimation()
        } else outline.alpha = 255
        canvas.drawRoundRect(shape, center, center, outline)
        val track = trackEnd - trackStart
        if (track <= 0) return
        val elapsed = (now - sampledAt).coerceAtLeast(0L)
        val current = if (seeking) (duration * preview).roundToInt()
            else (position + elapsed * speed).roundToInt().coerceIn(0, duration)
        val progress = if (duration > 0) current.toFloat() / duration else 0f
        paint.strokeWidth = 4 * dp
        paint.color = ink
        paint.alpha = 40
        canvas.drawLine(trackStart, trackY, trackEnd, trackY, paint)
        paint.color = accent
        canvas.drawLine(trackStart, trackY, trackStart + track * progress, trackY, paint)
        canvas.drawCircle(trackStart + track * progress, trackY, 4 * dp, paint)
        if (lastSecond != current / 1000) {
            lastSecond = current / 1000
            time = "${clock(current)} / ${clock(duration)}"
        }
        paint.color = ink
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 12 * dp
        canvas.drawText(time, (trackStart + trackEnd) / 2, height * .78f, paint)
    }

    override fun performClick(): Boolean {
        super.performClick()
        toggle()
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                downX = event.rawX; downY = event.rawY
                initialX = x; initialY = y
                dragging = false; cancelled = false
                button = !capsule || event.x < height
                seeking = capsule && duration > 0 && trackEnd > trackStart && event.x in trackStart..trackEnd &&
                    kotlin.math.abs(event.y - trackY) <= 10 * dp
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                cancelled = true
                seeking = false
                invalidate()
            }
        }
        if (cancelled) return true
        val dx = event.rawX - downX
        val dy = event.rawY - downY
        if (seeking) {
            preview = ((event.x - trackStart) / (trackEnd - trackStart)).coerceIn(0f, 1f)
            invalidate()
        } else if (dragging || dx * dx + dy * dy > slop * slop) {
            dragging = true
            x = (initialX + dx).coerceIn(leftLimit, leftLimit + spanX)
            y = (initialY + dy).coerceIn(topLimit, topLimit + spanY)
            if (spanX > 0) placement.horizontal = (x - leftLimit) / spanX
            if (spanY > 0) placement.vertical = (y - topLimit) / spanY
        }
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            if (seeking) {
                seeking = false
                seek((preview * duration).roundToInt())
            } else if (button && !dragging) performClick()
        }
        return true
    }
}
