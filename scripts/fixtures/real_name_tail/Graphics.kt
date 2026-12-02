package android.graphics

/** Minimal observable Android graphics boundary; all suffix/span logic is production code. */
open class Shader { enum class TileMode { CLAMP } }

class LinearGradient(val x: Float, val y: Float, val endX: Float, val endY: Float,
                     val startColor: Int, val endColor: Int, val tileMode: TileMode) : Shader()

class Typeface(val weight: Int = 400, val isItalic: Boolean = false, val source: Typeface? = null) {
    companion object {
        const val NORMAL = 0
        const val BOLD = 1
        fun create(current: Typeface?, weight: Int, italic: Boolean) = Typeface(weight, italic, current)
        fun create(current: Typeface?, style: Int) = Typeface(if (style == BOLD) 700 else 400, false, current)
    }
}

class RectF {
    var left = 0f
    var right = 0f
    fun set(left: Float, top: Float, right: Float, bottom: Float) {
        this.left = left
        this.right = right
    }
}

open class Paint {
    class FontMetricsInt(var top: Int = -10, var ascent: Int = -8, var descent: Int = 2, var bottom: Int = 3)
    var color = 0
    var shader: Shader? = null
    var typeface: Typeface? = null
    var isFakeBoldText = false
    var textSize = 20f
    val fontMetricsInt: FontMetricsInt get() = FontMetricsInt()
    open fun measureText(text: CharSequence, start: Int, end: Int): Float = (end - start) * 8f
}

class Canvas {
    data class Draw(val color: Int, val shader: Shader?, val bold: Boolean, val typeface: Typeface?)
    val rounds = mutableListOf<Draw>()
    val texts = mutableListOf<Draw>()
    var failText = false

    fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
        rounds += Draw(paint.color, paint.shader, paint.isFakeBoldText, paint.typeface)
    }
    fun drawText(text: CharSequence, start: Int, end: Int, x: Float, y: Float, paint: Paint) {
        if (failText) throw IllegalStateException("drawText")
        texts += Draw(paint.color, paint.shader, paint.isFakeBoldText, paint.typeface)
    }
}
