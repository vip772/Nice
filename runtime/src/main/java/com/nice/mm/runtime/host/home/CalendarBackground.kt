package com.nice.mm.runtime.host.home
import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
internal object CalendarBackground {
    const val SLOT = "home_calendar_background"
    const val REVISION = "calendar_background_revision"
    fun hasImage(context: Context) = HomeImages.hasImage(context, SLOT)
    fun load(context: Context) = HomeImages.load(context, SLOT)
}
/** Center crop only the background; never clips today's decoration or changes touch. */
internal class CalendarBackgroundDrawable(bitmap: Bitmap, private val radius: Float, opacity: Int) : Drawable() {
    private val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    private val imageWidth = bitmap.width.toFloat()
    private val imageHeight = bitmap.height.toFloat()
    private val rect = RectF()
    private val matrix = Matrix()
    private var customTransform = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        this.shader = this@CalendarBackgroundDrawable.shader
        alpha = opacity.coerceIn(0, 255)
    }
    override fun onBoundsChange(bounds: Rect) {
        rect.set(bounds)
        if (customTransform) { shader.setLocalMatrix(matrix); return }
        val scale = maxOf(bounds.width() / imageWidth, bounds.height() / imageHeight)
        matrix.setScale(scale, scale)
        matrix.postTranslate(bounds.left + (bounds.width() - imageWidth * scale) / 2f,
            bounds.top + (bounds.height() - imageHeight * scale) / 2f)
        shader.setLocalMatrix(matrix)
    }
    fun setTransform(value: Matrix) {
        customTransform = true
        matrix.set(value)
        shader.setLocalMatrix(matrix)
        invalidateSelf()
    }
    override fun draw(canvas: Canvas) { canvas.drawRoundRect(rect, radius, radius, paint) }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter; invalidateSelf() }
    @Deprecated("Deprecated in Android") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
