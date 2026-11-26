package com.nice.mm.runtime.host.bubble

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.NinePatch
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import com.nice.mm.core.feature.MessageBubbleSettings
import com.nice.mm.runtime.host.HostEnvironment
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure source image rules, with no global store, threads, disk polling or host hooks.
 * decode() is worker-only. Its caller must reserve the steady image plus crop transient BEFORE
 * entering, own every returned bitmap and defer recycling while a host drawable alias is live.
 * Integrated by BubbleImageOwner: reserve first; publish aliases only after full preparation.
 */
object MessageBubbleImage {
    class Asset internal constructor(
        val bitmap: Bitmap,
        val ninePatchChunk: ByteArray?,
        val padding: Rect?,
        val textColor: Int
    ) {
        fun newDrawable(): Drawable {
            check(!bitmap.isRecycled) { "Bubble image already released" }
            return MessageBubbleDrawable(bitmap, ninePatchChunk, padding)
        }
    }

    @JvmStatic fun acceptsDimensions(width: Int, height: Int): Boolean =
        width > 0 && height > 0 && width <= MessageBubbleSettings.MAX_DIMENSION &&
            height <= MessageBubbleSettings.MAX_DIMENSION &&
            width.toLong() * height <= MessageBubbleSettings.MAX_PIXELS

    /** No resize/downsample: retain the source's exact accepted dimensions and pixel limits. */
    @JvmStatic fun decode(file: File): Asset? {
        HostEnvironment.requireWorker()
        if (!file.isFile || file.length() <= 0 || file.length() > MessageBubbleSettings.MAX_FILE_BYTES) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (!acceptsDimensions(bounds.outWidth, bounds.outHeight)) return null
        val decodedPadding = Rect()
        val bitmap = FileInputStream(file).use { input ->
            BitmapFactory.decodeStream(input, decodedPadding,
                BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
        }?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 } ?: return null
        try {
            // Re-check decoder output instead of trusting only the preflight bounds pass.
            check(acceptsDimensions(bitmap.width, bitmap.height)) { "Bubble decoded image capacity" }
            val compiledChunk = bitmap.ninePatchChunk?.takeIf(NinePatch::isNinePatchChunk)
            if (compiledChunk != null) return Asset(bitmap, compiledChunk.copyOf(),
                decodedPadding.validPadding(), recommendedTextColor(bitmap))
            return decodeRawNinePatch(bitmap) ?: Asset(bitmap, null, null, recommendedTextColor(bitmap))
        } catch (error: Throwable) {
            if (!bitmap.isRecycled) bitmap.recycle()
            throw error
        }
    }

    private fun decodeRawNinePatch(source: Bitmap): Asset? {
        if (source.width < 3 || source.height < 3 || !hasRawNinePatchBorder(source)) return null
        val innerWidth = source.width - 2
        val innerHeight = source.height - 2
        val xDivs = markerSpan(source, horizontal = true, trailing = false)
            .takeIf { it.isNotEmpty() } ?: intArrayOf(0, innerWidth)
        val yDivs = markerSpan(source, horizontal = false, trailing = false)
            .takeIf { it.isNotEmpty() } ?: intArrayOf(0, innerHeight)
        val contentX = markerSpan(source, horizontal = true, trailing = true)
        val contentY = markerSpan(source, horizontal = false, trailing = true)
        val padding = if (contentX.size == 2 && contentY.size == 2) {
            Rect(
                contentX[0],
                contentY[0],
                (innerWidth - contentX[1]).coerceAtLeast(0),
                (innerHeight - contentY[1]).coerceAtLeast(0)
            )
        } else {
            null
        }
        val bitmap = Bitmap.createBitmap(source, 1, 1, innerWidth, innerHeight)
        try {
            source.recycle()
            val chunk = buildNinePatchChunk(xDivs, yDivs, padding)
                .takeIf { runCatching { NinePatch.isNinePatchChunk(it) }.getOrDefault(false) }
            return Asset(bitmap, chunk, padding, recommendedTextColor(bitmap))
        } catch (error: Throwable) {
            if (!bitmap.isRecycled) bitmap.recycle()
            throw error
        }
    }

    private fun hasRawNinePatchBorder(bitmap: Bitmap): Boolean {
        if (!isTransparent(bitmap.getPixel(0, 0)) ||
            !isTransparent(bitmap.getPixel(bitmap.width - 1, 0)) ||
            !isTransparent(bitmap.getPixel(0, bitmap.height - 1)) ||
            !isTransparent(bitmap.getPixel(bitmap.width - 1, bitmap.height - 1))
        ) {
            return false
        }
        var topMarker = false
        var leftMarker = false
        for (x in 1 until bitmap.width - 1) {
            val top = bitmap.getPixel(x, 0)
            if (!isTransparent(top) && !isBlackMarker(top)) return false
            if (isBlackMarker(top)) topMarker = true
            val bottom = bitmap.getPixel(x, bitmap.height - 1)
            if (!isTransparent(bottom) && !isBlackMarker(bottom)) return false
        }
        for (y in 1 until bitmap.height - 1) {
            val left = bitmap.getPixel(0, y)
            if (!isTransparent(left) && !isBlackMarker(left)) return false
            if (isBlackMarker(left)) leftMarker = true
            val right = bitmap.getPixel(bitmap.width - 1, y)
            if (!isTransparent(right) && !isBlackMarker(right)) return false
        }
        return topMarker && leftMarker
    }

    private fun markerSpan(bitmap: Bitmap, horizontal: Boolean, trailing: Boolean): IntArray {
        val length = if (horizontal) bitmap.width else bitmap.height
        var first = -1
        var last = -1
        for (coordinate in 1 until length - 1) {
            val pixel = if (horizontal) {
                bitmap.getPixel(coordinate, if (trailing) bitmap.height - 1 else 0)
            } else {
                bitmap.getPixel(if (trailing) bitmap.width - 1 else 0, coordinate)
            }
            if (isBlackMarker(pixel)) {
                if (first < 0) first = coordinate - 1
                last = coordinate
            }
        }
        return if (first >= 0 && last > first) intArrayOf(first, last) else intArrayOf()
    }

    private fun buildNinePatchChunk(xDivs: IntArray, yDivs: IntArray, padding: Rect?): ByteArray {
        val colors = IntArray((xDivs.size + 1) * (yDivs.size + 1)) { NO_COLOR }
        return ByteBuffer.allocate(32 + (xDivs.size + yDivs.size + colors.size) * 4)
            .order(ByteOrder.nativeOrder())
            .apply {
                put(1.toByte())
                put(xDivs.size.toByte())
                put(yDivs.size.toByte())
                put(colors.size.toByte())
                putInt(0)
                putInt(0)
                putInt(padding?.left ?: 0)
                putInt(padding?.right ?: 0)
                putInt(padding?.top ?: 0)
                putInt(padding?.bottom ?: 0)
                putInt(0)
                xDivs.forEach { putInt(it) }
                yDivs.forEach { putInt(it) }
                colors.forEach { putInt(it) }
            }
            .array()
    }

    private fun isTransparent(color: Int): Boolean = color ushr 24 == 0

    private fun isBlackMarker(color: Int): Boolean {
        return color ushr 24 != 0 && color and 0x00FFFFFF == 0
    }

    private fun recommendedTextColor(bitmap: Bitmap): Int {
        val stepX = (bitmap.width / 32).coerceAtLeast(1)
        val stepY = (bitmap.height / 32).coerceAtLeast(1)
        var luminance = 0.0
        var samples = 0
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val color = bitmap.getPixel(x, y)
                if (Color.alpha(color) >= 96) {
                    luminance += (0.299 * Color.red(color) +
                        0.587 * Color.green(color) +
                        0.114 * Color.blue(color)) / 255.0
                    samples++
                }
                x += stepX
            }
            y += stepY
        }
        return if (samples > 0 && luminance / samples >= 0.58) Color.BLACK else Color.WHITE
    }

    private fun Rect.validPadding(): Rect? {
        return takeIf {
            left >= 0 && top >= 0 && right >= 0 && bottom >= 0 &&
                (left + top + right + bottom > 0)
        }?.let(::Rect)
    }

    private class MessageBubbleDrawable(
        bitmap: Bitmap,
        chunk: ByteArray?,
        padding: Rect?
    ) : Drawable() {
        private val bitmap = bitmap
        private val ninePatch = chunk?.let {
            runCatching {
                if (NinePatch.isNinePatchChunk(it)) NinePatch(bitmap, it, "NiceMessageBubble") else null
            }.getOrNull()
        }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val contentPadding = padding?.let(::Rect)
        private var baseAlpha = 255
        private var pressed = false

        override fun draw(canvas: Canvas) {
            paint.alpha = if (pressed) (baseAlpha * PRESSED_ALPHA).toInt() else baseAlpha
            val patch = ninePatch
            if (patch != null) {
                patch.draw(canvas, bounds, paint)
            } else {
                canvas.drawBitmap(bitmap, null, bounds, paint)
            }
        }

        override fun setAlpha(alpha: Int) {
            baseAlpha = alpha.coerceIn(0, 255)
            invalidateSelf()
        }

        override fun getAlpha(): Int = baseAlpha

        override fun getPadding(padding: Rect): Boolean {
            val value = contentPadding ?: return false
            padding.set(value)
            return true
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Android")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        override fun isStateful(): Boolean = true

        override fun onStateChange(state: IntArray): Boolean {
            val nextPressed = state.contains(android.R.attr.state_pressed)
            if (nextPressed == pressed) return false
            pressed = nextPressed
            invalidateSelf()
            return true
        }
    }

    private const val NO_COLOR = 1
    private const val PRESSED_ALPHA = 0.82f
}
