package com.nice.mm.runtime.host.voice

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import java.io.DataInputStream
import java.io.InputStream
import java.nio.ByteBuffer

/** NVB1: transparent parts and baked poses. No I/O, bitmap decoding or mesh construction in draw. */
class FloatingVoiceBallet private constructor(
    private val textures: Array<Bitmap>,
    private val poses: Array<Pose>,
) {
    private class Pose(val blink: Boolean, val layers: Array<FloatArray>)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val play = Path().apply {
        moveTo(PLAY_X - 4f, PLAY_Y - 6f)
        lineTo(PLAY_X + 6f, PLAY_Y)
        lineTo(PLAY_X - 4f, PLAY_Y + 6f)
        close()
    }

    fun draw(canvas: Canvas, playing: Boolean, elapsed: Long, accent: Int, onAccent: Int) {
        val index = if (playing) ((elapsed / FRAME_MS) % poses.size).toInt() else 0
        val pose = poses[index]
        for (i in columns.indices) {
            val part = if (i == columns.lastIndex && pose.blink) textures.lastIndex else i
            // A separate zero-offset grid per layer also works on Android 8.1.
            canvas.drawBitmapMesh(textures[part], columns[i], rows[i], pose.layers[i], 0, null, 0, ink)
        }
        ink.color = -1
        canvas.drawCircle(PLAY_X, PLAY_Y, 14f, ink)
        ink.color = accent
        canvas.drawCircle(PLAY_X, PLAY_Y, 12.5f, ink)
        ink.color = onAccent
        if (playing) {
            ink.strokeWidth = 3f
            canvas.drawLine(PLAY_X - 3f, PLAY_Y - 5f, PLAY_X - 3f, PLAY_Y + 5f, ink)
            canvas.drawLine(PLAY_X + 3f, PLAY_Y - 5f, PLAY_X + 3f, PLAY_Y + 5f, ink)
        } else canvas.drawPath(play, ink)
        canvas.drawVoiceClose(ink, CLOSE_X, CLOSE_Y)
    }

    companion object {
        const val WIDTH = 104
        const val HEIGHT = 130
        const val CLOSE_X = 90f
        const val CLOSE_Y = 14f
        const val PLAY_X = 19f
        const val PLAY_Y = 111f
        const val FRAME_MS = 40L
        const val ASSET = "nice/voice/ballet.nvb"
        // Train, lifted leg, planted leg, right arm, left arm, body. Closed eyes reuse the body grid.
        private val columns = intArrayOf(16, 4, 3, 8, 13, 20)
        private val rows = intArrayOf(10, 13, 14, 12, 4, 22)
        private val widths = intArrayOf(313, 82, 62, 82, 151, 264, 264)
        private val heights = intArrayOf(167, 264, 291, 132, 46, 287, 287)

        /** Caller owns the input. The settings card reads only the resting pose. */
        @JvmStatic fun read(input: InputStream, preview: Boolean): FloatingVoiceBallet {
            val data = DataInputStream(input.buffered())
            require(data.readInt() == 0x4e564231)
            val buffer = ByteArray(96 * 1024)
            val bytes = ByteBuffer.wrap(buffer)
            val textures = Array(widths.size) { i ->
                val length = data.readInt()
                require(length in 33..buffer.size)
                data.readFully(buffer, 0, length)
                // Validate PNG signature and IHDR bounds before asking the platform to allocate.
                require(bytes.getLong(0) == -8552249625308161526L && bytes.getInt(12) == 0x49484452)
                require(bytes.getInt(16) == widths[i] && bytes.getInt(20) == heights[i])
                checkNotNull(BitmapFactory.decodeByteArray(buffer, 0, length))
            }
            val sizes = IntArray(columns.size) { (columns[it] + 1) * (rows[it] + 1) * 2 }
            val frameBytes = sizes.sum() * 2
            val poses = Array(if (preview) 1 else 130) {
                val blink = data.readBoolean()
                data.readFully(buffer, 0, frameBytes)
                bytes.rewind()
                Pose(blink, Array(sizes.size) { i -> FloatArray(sizes[i]) { bytes.short / 128f } })
            }
            return FloatingVoiceBallet(textures, poses)
        }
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
