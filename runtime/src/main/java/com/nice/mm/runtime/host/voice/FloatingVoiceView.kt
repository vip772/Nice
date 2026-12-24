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
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import com.nice.mm.core.feature.VoicePlaybackTakeoverSettings as T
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
    private val dismiss: () -> Unit,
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
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f }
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
    private enum class Touch { NONE, DRAG, SEEK, PLAY, CLOSE, CANCELLED }
    private var touch = Touch.NONE
    private var retired = false
    private var ballet: FloatingVoiceBallet? = null
    private var balletStart = 0L
    private var balletFramePosted = false
    private val balletFrame = Runnable {
        balletFramePosted = false
        invalidate()
    }
    private var preview = 0f
    private var position = 0
    private var duration = 0
    private var speed = 0f
    private var sampledAt = 0L
    private var lastSecond = -1
    private var time = ""
    // Drawing and hit testing use the same design units, including in a constrained window.
    private val trackStart = 54f
    private val trackEnd = 160f
    private val trackY = 18.72f
    private var capsule = false
    private var standaloneIcon = true
    private val artWidth get() = if (ballet != null) FloatingVoiceBallet.WIDTH else if (capsule) 198 else 52
    private val artHeight get() = if (ballet != null) FloatingVoiceBallet.HEIGHT else 52
    private val closeX get() = if (ballet != null) FloatingVoiceBallet.CLOSE_X else if (capsule) 179f else 42f
    private val closeY get() = if (ballet != null) FloatingVoiceBallet.CLOSE_Y else if (capsule) 26f else 10f

    init {
        isClickable = true
        isFocusable = true
        elevation = 8 * dp
        arrow.moveTo(21f, 17f)
        arrow.lineTo(35f, 26f)
        arrow.lineTo(21f, 35f)
        arrow.close()
        shape.set(2f, 2f, 50f, 50f)
    }

    fun display(style: String, millis: Int, length: Int, rate: Float, sample: Long, art: FloatingVoiceBallet?) {
        val wide = style == T.CAPSULE
        val icon = style == T.ICON
        if (art != null && rate > 0f && (speed <= 0f || art !== ballet)) {
            balletStart = SystemClock.uptimeMillis()
        }
        if (wide != capsule || icon != standaloneIcon || art !== ballet) {
            touch = Touch.CANCELLED
            capsule = wide
            standaloneIcon = icon
            ballet = art
            shape.set(2f, 2f, artWidth - 2f, 50f)
            outline.shader = if (wide) SweepGradient(99f, 26f,
                intArrayOf(accent, 0xff18cbb5.toInt(), 0xff5993ff.toInt(), 0xffe650ae.toInt(), accent), null) else null
            requestLayout()
        }
        if (art == null || rate <= 0f) stopBalletFrame()
        position = millis.coerceIn(0, length)
        if (duration != length) lastSecond = -1
        duration = length
        speed = rate
        sampledAt = sample
        contentDescription = if (speed > 0) "暂停语音" else "播放语音"
        invalidate()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val scale = minOf(dp, MeasureSpec.getSize(widthSpec).toFloat() / artWidth,
            MeasureSpec.getSize(heightSpec).toFloat() / artHeight)
        setMeasuredDimension((artWidth * scale).roundToInt(), (artHeight * scale).roundToInt())
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        rootWidth = -1
        onGlobalLayout()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnGlobalLayoutListener(this)
    }

    override fun onDetachedFromWindow() {
        touch = Touch.CANCELLED
        stopBalletFrame()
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

    private fun stopBalletFrame() {
        if (balletFramePosted) {
            removeCallbacks(balletFrame)
            balletFramePosted = false
        }
    }

    // A migrated or failed-to-remove view must not address the current session.
    fun retire() {
        retired = true
        touch = Touch.CANCELLED
        ballet = null
        stopBalletFrame()
    }

    override fun onDraw(canvas: Canvas) {
        if (retired) return
        val playing = speed > 0f
        val art = ballet
        val elapsed = if (playing && art != null) (SystemClock.uptimeMillis() - balletStart).coerceAtLeast(0L) else 0L
        canvas.save()
        canvas.scale(width.toFloat() / artWidth, height.toFloat() / artHeight)
        if (art != null) {
            art.draw(canvas, playing, elapsed)
        } else {
            drawStandard(canvas, playing)
            canvas.drawVoiceClose(paint, closeX, closeY)
        }
        canvas.restore()
        if (!playing || !isAttachedToWindow || !isShown || windowVisibility != VISIBLE) return
        if (capsule) postInvalidateOnAnimation()
        else if (art != null && !balletFramePosted) {
            balletFramePosted = true
            postOnAnimationDelayed(balletFrame, FloatingVoiceBallet.FRAME_MS - elapsed % FloatingVoiceBallet.FRAME_MS)
        }
    }

    private fun drawStandard(canvas: Canvas, playing: Boolean) {
        val center = 26f
        if (standaloneIcon) {
            canvas.drawVoiceIconFace(paint, accent)
        } else {
            // Keep the capsule and the temporary icon during artwork loading unchanged.
            paint.color = if (capsule) surface else accent
            canvas.drawRoundRect(shape, center, center, paint)
        }
        paint.color = if (capsule) accent else onAccent
        if (playing) {
            paint.strokeWidth = 4f
            canvas.drawLine(center - 4, center - 7, center - 4, center + 7, paint)
            canvas.drawLine(center + 4, center - 7, center + 4, center + 7, paint)
        } else canvas.drawPath(arrow, paint)
        if (!capsule) return

        val now = SystemClock.uptimeMillis()
        if (playing) {
            val phase = (now % 3200L) / 3200f
            matrix.setRotate(phase * 360f, 99f, center)
            outline.shader?.setLocalMatrix(matrix)
            outline.alpha = (192 + 63 * sin(phase * 4f * Math.PI)).roundToInt()
        } else outline.alpha = 255
        canvas.drawRoundRect(shape, center, center, outline)
        val track = trackEnd - trackStart
        val elapsed = (now - sampledAt).coerceAtLeast(0L)
        val current = if (touch == Touch.SEEK) (duration * preview).roundToInt()
            else (position + elapsed * speed).roundToInt().coerceIn(0, duration)
        val progress = if (duration > 0) current.toFloat() / duration else 0f
        paint.strokeWidth = 4f
        paint.color = ink
        paint.alpha = 40
        canvas.drawLine(trackStart, trackY, trackEnd, trackY, paint)
        paint.color = accent
        canvas.drawLine(trackStart, trackY, trackStart + track * progress, trackY, paint)
        canvas.drawCircle(trackStart + track * progress, trackY, 4f, paint)
        if (lastSecond != current / 1000) {
            lastSecond = current / 1000
            time = "${clock(current)} / ${clock(duration)}"
        }
        paint.color = ink
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 12f
        canvas.drawText(time, (trackStart + trackEnd) / 2, 40.56f, paint)
    }

    override fun performClick(): Boolean {
        if (retired) return false
        super.performClick()
        toggle()
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        if (action != AccessibilityNodeInfo.ACTION_DISMISS) return super.performAccessibilityAction(action, arguments)
        if (retired) return false
        dismiss()
        return true
    }

    private fun onCloseBadge(px: Float, py: Float): Boolean {
        val dx = px - closeX
        val dy = py - closeY
        val radius = if (ballet != null) 19f else if (capsule) 17f else 14f
        return dx * dx + dy * dy <= radius * radius
    }

    private fun target(px: Float, py: Float): Touch {
        if (onCloseBadge(px, py)) return Touch.CLOSE
        val art = ballet
        if (art != null) return if (art.hitsFigure(px, py)) Touch.PLAY else Touch.NONE
        if (!capsule || px < 52f) return Touch.PLAY
        if (duration > 0 && px in trackStart..trackEnd && kotlin.math.abs(py - trackY) <= 10f) return Touch.SEEK
        return Touch.NONE
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (retired || width == 0 || height == 0) return false
        val px = event.x * artWidth / width
        val py = event.y * artHeight / height
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                downX = event.rawX; downY = event.rawY
                initialX = x; initialY = y
                touch = target(px, py)
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                touch = Touch.CANCELLED
                invalidate()
            }
        }
        if (touch == Touch.CANCELLED) return true
        val dx = event.rawX - downX
        val dy = event.rawY - downY
        if (touch == Touch.SEEK) {
            preview = ((px - trackStart) / (trackEnd - trackStart)).coerceIn(0f, 1f)
            invalidate()
        } else if (touch == Touch.DRAG || dx * dx + dy * dy > slop * slop) {
            touch = Touch.DRAG
            x = (initialX + dx).coerceIn(leftLimit, leftLimit + spanX)
            y = (initialY + dy).coerceIn(topLimit, topLimit + spanY)
            if (spanX > 0) placement.horizontal = (x - leftLimit) / spanX
            if (spanY > 0) placement.vertical = (y - topLimit) / spanY
        }
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val released = touch
            touch = Touch.NONE
            when (released) {
                Touch.SEEK -> seek((preview * duration).roundToInt())
                Touch.CLOSE -> if (onCloseBadge(px, py)) dismiss()
                Touch.PLAY -> {
                    // A dancing limb can move away between DOWN and UP. Drag/cancel already won above.
                    val clicked = if (ballet != null) !onCloseBadge(px, py) else target(px, py) == Touch.PLAY
                    if (clicked) performClick()
                }
                else -> Unit
            }
        }
        return true
    }
}
