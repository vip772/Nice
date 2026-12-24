package com.nice.mm.runtime.host.voice

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.sin

/** Original corgi artwork. The picker and the live control share this 132 × 76 coordinate space. */
class FloatingVoiceDog {
    companion object {
        const val WIDTH = 132
        const val HEIGHT = 76
        const val PLAY_X = 73f
        const val PLAY_Y = 42f
        const val CLOSE_X = 118f
        const val CLOSE_Y = 14f
        private val cocoa = 0xff542e24.toInt()
        private val honey = 0xffffb33f.toInt()
        private val amber = 0xffed8429.toInt()
        private val cream = 0xfffff6df.toInt()
        private val rose = 0xffff9287.toInt()
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = cocoa
        strokeWidth = 1.9f
    }
    private val tail = Path().apply {
        moveTo(94f, 37f)
        cubicTo(112f, 36f, 106f, 22f, 116f, 15f)
        cubicTo(128f, 23f, 125f, 48f, 97f, 49f)
        close()
    }
    private val tailTip = Path().apply {
        moveTo(110f, 27f)
        cubicTo(111f, 22f, 113f, 18f, 116f, 15f)
        cubicTo(121f, 19f, 123f, 24f, 122f, 30f)
        lineTo(118f, 27f); lineTo(115f, 31f); lineTo(114f, 26f); close()
    }
    private val torso = Path().apply {
        moveTo(29f, 40f)
        cubicTo(32f, 22f, 54f, 24f, 71f, 24f)
        cubicTo(88f, 24f, 104f, 20f, 106f, 41f)
        cubicTo(108f, 55f, 97f, 62f, 81f, 61f)
        lineTo(49f, 61f)
        cubicTo(36f, 61f, 27f, 55f, 29f, 40f); close()
    }
    private val bib = Path().apply {
        moveTo(30f, 40f)
        cubicTo(39f, 37f, 42f, 34f, 47f, 31f)
        cubicTo(53f, 53f, 58f, 57f, 79f, 56f)
        cubicTo(89f, 56f, 101f, 49f, 105f, 42f)
        cubicTo(106f, 54f, 95f, 61f, 81f, 61f)
        lineTo(49f, 61f); cubicTo(36f, 61f, 28f, 55f, 30f, 40f); close()
    }
    private val paw = Path().apply {
        moveTo(-6f, 0f); lineTo(-6f, 10f)
        cubicTo(-12f, 12f, -10f, 19f, -5f, 19f)
        lineTo(2f, 19f); cubicTo(7f, 19f, 7f, 11f, 7f, 0f); close()
    }
    private val sock = Path().apply {
        moveTo(-6f, 10f); cubicTo(-12f, 12f, -10f, 19f, -5f, 19f)
        lineTo(2f, 19f); cubicTo(5f, 19f, 6f, 16f, 6f, 12f)
        cubicTo(2f, 10f, -2f, 13f, -6f, 10f); close()
    }
    private val ear = Path().apply {
        moveTo(-9f, 1f); cubicTo(-9f, -8f, -4f, -22f, 0f, -21f)
        cubicTo(5f, -20f, 10f, -9f, 10f, 1f); close()
    }
    private val inside = Path().apply {
        moveTo(-5f, -3f); cubicTo(-5f, -11f, 0f, -20f, 2f, -13f)
        lineTo(6f, -3f); close()
    }
    private val head = Path().apply {
        moveTo(7f, 34f)
        cubicTo(9f, 21f, 18f, 15f, 30f, 15f)
        cubicTo(46f, 15f, 53f, 25f, 53f, 37f)
        cubicTo(59f, 42f, 53f, 54f, 34f, 55f)
        cubicTo(18f, 57f, 4f, 51f, 4f, 42f)
        cubicTo(4f, 38f, 5f, 36f, 7f, 34f); close()
    }
    private val blaze = Path().apply {
        moveTo(5f, 40f)
        cubicTo(21f, 39f, 20f, 31f, 25f, 20f)
        cubicTo(28f, 17f, 30f, 32f, 34f, 35f)
        cubicTo(40f, 40f, 49f, 39f, 54f, 43f)
        cubicTo(52f, 51f, 44f, 55f, 30f, 55f)
        cubicTo(16f, 55f, 4f, 50f, 5f, 40f); close()
    }
    private val grin = Path().apply {
        moveTo(17f, 42f); cubicTo(20f, 44f, 23f, 43f, 25f, 41f)
        cubicTo(28f, 44f, 31f, 44f, 34f, 41f)
        cubicTo(32f, 53f, 21f, 54f, 17f, 42f); close()
    }
    private val play = Path().apply {
        moveTo(69f, 35f); lineTo(80f, 42f); lineTo(69f, 49f); close()
    }

    private fun Canvas.colorPath(path: Path, color: Int) {
        fill.color = color
        drawPath(path, fill)
    }
    private fun Canvas.pawAt(x: Float, angle: Float, near: Boolean) {
        save()
        translate(x, if (near) 51f else 49f)
        rotate(angle)
        colorPath(paw, if (near) honey else amber)
        colorPath(sock, if (near) cream else 0xfff4cf9d.toInt())
        drawPath(paw, edge)
        restore()
    }
    private fun Canvas.earAt(x: Float, angle: Float) {
        save()
        translate(x, 26f); rotate(angle)
        colorPath(ear, honey); colorPath(inside, rose); drawPath(ear, edge)
        restore()
    }
    private fun Canvas.eyeAt(x: Float) {
        fill.color = cocoa; drawCircle(x, 33f, 3.1f, fill)
        fill.color = -1; drawCircle(x - .8f, 32f, 1.1f, fill)
    }

    /** Only the animal moves. The transport button and the close target stay still. */
    fun draw(canvas: Canvas, playing: Boolean, uptime: Long, accent: Int, onAccent: Int) = with(canvas) {
        val phase = (uptime % 460L) * (2 * Math.PI / 460.0)
        val stride = if (playing) sin(phase).toFloat() else 0f
        val bounce = stride * stride
        save()
        translate(0f, -2.6f * bounce)
        save()
        rotate(stride * 10f, 99f, 39f)
        colorPath(tail, honey); colorPath(tailTip, cream); drawPath(tail, edge)
        restore()
        pawAt(55f, -stride * 40f, false); pawAt(83f, stride * 40f, false)
        pawAt(41f, stride * 43f, true); pawAt(96f, -stride * 43f, true)
        colorPath(torso, honey); colorPath(bib, cream); drawPath(torso, edge)
        fill.color = 0xff159691.toInt(); fill.strokeWidth = 5f
        drawLine(40f, 54f, 53f, 39f, fill)
        fill.color = cocoa; drawCircle(47f, 55f, 4f, fill)
        fill.color = 0xffffdb56.toInt(); drawCircle(47f, 55f, 3f, fill)
        save()
        rotate(stride * 3f, 35f, 43f)
        earAt(16f, -21f + stride * 9f); earAt(43f, 23f + stride * 10f)
        colorPath(head, honey); colorPath(blaze, cream); drawPath(head, edge)
        fill.color = rose; drawCircle(11f, 39f, 2.6f, fill); drawCircle(44f, 39f, 3f, fill)
        eyeAt(16f); eyeAt(36f)
        fill.color = cocoa; fill.strokeWidth = 4.8f
        drawLine(23.6f, 37.5f, 26.4f, 37.5f, fill)
        colorPath(grin, cocoa)
        fill.color = rose; fill.strokeWidth = 3.6f
        drawLine(24f, 48f, 28f, 48f, fill)
        restore()
        restore()
        fill.color = cream; drawCircle(PLAY_X, PLAY_Y, 15.5f, fill)
        fill.color = accent; drawCircle(PLAY_X, PLAY_Y, 13.7f, fill)
        fill.color = onAccent
        if (playing) {
            fill.strokeWidth = 3.6f
            drawLine(69.5f, 37f, 69.5f, 47f, fill); drawLine(76.5f, 37f, 76.5f, 47f, fill)
        } else drawPath(play, fill)
        drawVoiceClose(fill, CLOSE_X, CLOSE_Y)
    }
}

/** Draw in design units. A light rim keeps the small badge readable over a dark chat. */
internal fun Canvas.drawVoiceClose(paint: Paint, x: Float, y: Float) {
    paint.color = -1
    drawCircle(x, y, 9.5f, paint)
    paint.color = 0xff383342.toInt()
    drawCircle(x, y, 8f, paint)
    paint.color = -1
    paint.strokeWidth = 1.8f
    drawLine(x - 3f, y - 3f, x + 3f, y + 3f, paint)
    drawLine(x + 3f, y - 3f, x - 3f, y + 3f, paint)
}
