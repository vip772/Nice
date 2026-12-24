package com.nice.mm.runtime.host.voice

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import java.io.DataInputStream
import java.io.InputStream
import java.nio.ByteBuffer

/** NVB1: transparent parts and baked poses. No I/O, bitmap decoding or mesh construction in draw. */
class FloatingVoiceBallet private constructor(
    private val textures: Array<Bitmap>,
    private val poses: Array<Pose>,
    private val hitOffsets: Array<IntArray>,
) {
    private class Pose(val blink: Boolean, val layers: Array<FloatArray>)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var displayed = poses[0]

    // Test the last rendered mesh, not an estimated frame or the transparent canvas rectangle.
    internal fun hitsFigure(x: Float, y: Float): Boolean {
        for (i in hitOffsets.indices) {
            val points = displayed.layers[i]
            for (offset in hitOffsets[i]) {
                val dx = x - points[offset]
                val dy = y - points[offset + 1]
                if (dx * dx + dy * dy <= HIT_RADIUS * HIT_RADIUS) return true
            }
        }
        return false
    }

    fun draw(canvas: Canvas, playing: Boolean, elapsed: Long) {
        val index = if (playing) ((elapsed / FRAME_MS) % poses.size).toInt() else 0
        val pose = poses[index]
        for (i in columns.indices) {
            val part = if (i == columns.lastIndex && pose.blink) textures.lastIndex else i
            // A separate zero-offset grid per layer also works on Android 8.1.
            canvas.drawBitmapMesh(textures[part], columns[i], rows[i], pose.layers[i], 0, null, 0, ink)
        }
        displayed = pose
        canvas.drawVoiceClose(ink, CLOSE_X, CLOSE_Y)
    }

    companion object {
        const val WIDTH = 104
        const val HEIGHT = 130
        const val CLOSE_X = 90f
        const val CLOSE_Y = 14f
        // Cover a mesh interval plus finger tolerance around thin arms and legs.
        private const val HIT_RADIUS = 7f
        const val FRAME_MS = 40L
        const val ASSET = "nice/voice/ballet.nvb"
        // Train, lifted leg, planted leg, right arm, left arm, body. Closed eyes reuse the body grid.
        private val columns = intArrayOf(16, 4, 3, 8, 13, 20)
        private val rows = intArrayOf(10, 13, 14, 12, 4, 22)
        private val widths = intArrayOf(313, 82, 62, 82, 151, 264, 264)
        private val heights = intArrayOf(167, 264, 291, 132, 46, 287, 287)

        // Only once on the asset worker. Both eye states share the same body silhouette.
        private fun visibleOffsets(i: Int, bitmap: Bitmap): IntArray {
            val cols = columns[i]
            val rows = rows[i]
            val offsets = IntArray((cols + 1) * (rows + 1))
            var count = 0
            for (row in 0..rows) {
                val y = (row * (heights[i] - 1) + rows / 2) / rows
                for (col in 0..cols) {
                    val x = (col * (widths[i] - 1) + cols / 2) / cols
                    if ((bitmap.getPixel(x, y) ushr 24) > 32) {
                        offsets[count++] = 2 * (row * (cols + 1) + col)
                    }
                }
            }
            return offsets.copyOf(count)
        }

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
            val hits = if (preview) emptyArray() else Array(columns.size) { visibleOffsets(it, textures[it]) }
            return FloatingVoiceBallet(textures, poses, hits)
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
